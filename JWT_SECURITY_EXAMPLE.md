# JWT Security — How It Would Work in This Project

This file is a **teaching reference only** — nothing here is wired into the running app.
It shows every piece needed to add JWT authentication, in the order you'd build it.

---

## 1. Add Dependencies (`pom.xml`)

```xml
<!-- Spring Security -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-security</artifactId>
</dependency>

<!-- JWT library (JJWT) -->
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>
    <version>0.12.5</version>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-impl</artifactId>
    <version>0.12.5</version>
    <scope>runtime</scope>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-jackson</artifactId>
    <version>0.12.5</version>
    <scope>runtime</scope>
</dependency>
```

---

## 2. The Full JWT Flow (in plain English)

```
POST /api/auth/login  (email + password)
        |
        v
  AuthController
        |-- calls --> UserService.authenticate(email, password)
        |                  |-- looks up User by email
        |                  |-- checks password (BCrypt)
        |                  |-- throws if wrong
        |
        |-- calls --> JwtUtil.generateToken(email)
        |                  |-- signs a token with a secret key
        |                  |-- embeds email + expiry inside
        |
        v
  Returns: { "token": "eyJhbGci..." }

---- every subsequent request ----

GET /api/bookings  (Authorization: Bearer eyJhbGci...)
        |
        v
  JwtAuthenticationFilter  (runs before every controller)
        |-- reads the Authorization header
        |-- calls JwtUtil.validateToken(token)
        |       |-- checks signature
        |       |-- checks expiry
        |-- extracts email from token
        |-- puts a Spring Security "principal" into the request context
        |
        v
  SecurityConfig decides: is this endpoint public or protected?
        |-- /api/auth/**  -> public (no token needed)
        |-- /api/**       -> protected (token required)
        |
        v
  Controller runs normally — it can call SecurityContextHolder
  to find out WHO made the request
```

---

## 3. `JwtUtil.java` — Generates and validates tokens

```java
package com.airline.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;

/**
 * Single responsibility: create and verify JWT tokens.
 * Nothing in here knows about HTTP or Spring MVC.
 */
@Component
public class JwtUtil {

    // In a real app this comes from application.properties — never hardcode secrets.
    private static final String SECRET = "change-me-to-a-256-bit-secret-key-in-prod!!";
    private static final long EXPIRY_MS = 24 * 60 * 60 * 1000; // 24 hours

    private final SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes());

    /** Creates a signed JWT. The subject is the user's email. */
    public String generateToken(String email) {
        return Jwts.builder()
                .subject(email)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + EXPIRY_MS))
                .signWith(key)
                .compact();
    }

    /** Returns the email embedded in the token, or throws if invalid/expired. */
    public String extractEmail(String token) {
        return parseClaims(token).getSubject();
    }

    public boolean isTokenValid(String token) {
        try {
            parseClaims(token); // throws on bad signature or expiry
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
```

---

## 4. `JwtAuthenticationFilter.java` — Intercepts every request

```java
package com.airline.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Runs once per HTTP request, before any controller.
 * If the request carries a valid JWT, it stamps the security context
 * so Spring Security treats the request as authenticated.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;

    public JwtAuthenticationFilter(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");

        // No token → let the request through; SecurityConfig will reject it
        // if the endpoint requires authentication.
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }

        String token = header.substring(7); // strip "Bearer "

        if (jwtUtil.isTokenValid(token)) {
            String email = jwtUtil.extractEmail(token);

            // Tell Spring Security "this request is authenticated as <email>".
            // We pass no roles here — add GrantedAuthority objects for RBAC.
            var auth = new UsernamePasswordAuthenticationToken(
                    email, null, List.of()
            );
            SecurityContextHolder.getContext().setAuthentication(auth);
        }

        chain.doFilter(request, response);
    }
}
```

---

## 5. `SecurityConfig.java` — Decides which endpoints need a token

```java
package com.airline.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Central security policy.
 * Rule of thumb: everything is locked down unless explicitly opened here.
 */
@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
                // Disable CSRF — JWTs are stateless; CSRF only matters for session cookies.
                .csrf(csrf -> csrf.disable())

                // Never create an HTTP session — each request must carry its own token.
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                .authorizeHttpRequests(auth -> auth
                        // Anyone can log in or register.
                        .requestMatchers("/api/auth/**").permitAll()
                        // Reading flights is public — browsing before buying.
                        .requestMatchers(HttpMethod.GET, "/api/flights/**").permitAll()
                        // Everything else requires a valid JWT.
                        .anyRequest().authenticated()
                )

                // Slot our filter in before Spring's own username/password filter.
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)

                .build();
    }

    /** BCrypt is the standard password hashing algorithm. Cost factor 12 is typical for prod. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
```

---

## 6. `AuthController.java` — The login endpoint

```java
package com.airline.controller;

import com.airline.security.JwtUtil;
import com.airline.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Only two jobs: accept credentials, return a token.
 * No business logic lives here — UserService does the credential check.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService userService;
    private final JwtUtil jwtUtil;

    public AuthController(UserService userService, JwtUtil jwtUtil) {
        this.userService = userService;
        this.jwtUtil = jwtUtil;
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@RequestBody LoginRequest request) {
        // UserService throws if credentials are wrong — GlobalExceptionHandler maps it to 401.
        userService.authenticate(request.email(), request.password());

        String token = jwtUtil.generateToken(request.email());
        return ResponseEntity.ok(Map.of("token", token));
    }

    /** Simple record — @Jacksonized not needed because records deserialize fine in Spring Boot 3. */
    public record LoginRequest(String email, String password) {}
}
```

---

## 7. Changes to `UserService` — Password hashing

```java
// In UserService, when CREATING a user:
private final PasswordEncoder passwordEncoder; // injected via constructor

public UserResponse createUser(UserRequest request) {
    String hashedPassword = passwordEncoder.encode(request.password());
    User user = User.builder()
            // ... other fields ...
            .password(hashedPassword)   // never store plain text
            .build();
    return toResponse(userRepository.save(user));
}

// New method — called by AuthController:
public void authenticate(String email, String rawPassword) {
    User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new BookingException("Invalid credentials"));

    // BCrypt compares the raw input against the stored hash.
    if (!passwordEncoder.matches(rawPassword, user.getPassword())) {
        throw new BookingException("Invalid credentials");
    }
    // Same error message for both cases — don't leak whether the email exists.
}
```

---

## 8. Reading "who is logged in" from a Controller

```java
// Inside any protected controller method:
import org.springframework.security.core.context.SecurityContextHolder;

@PostMapping
public ResponseEntity<BookingResponse> createBooking(@RequestBody BookingRequest request) {
    // The filter already validated the token — this is safe to call.
    String currentUserEmail = (String) SecurityContextHolder
            .getContext()
            .getAuthentication()
            .getPrincipal();

    // You could use this to enforce "users can only see their own bookings", etc.
    return ResponseEntity.status(HttpStatus.CREATED)
            .body(bookingService.createBooking(request));
}
```

---

## 9. How to test it with curl

```bash
# 1. Login — get a token
curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"secret"}' | jq .

# Response: { "token": "eyJhbGciOiJIUzI1NiJ9..." }

# 2. Use the token on a protected endpoint
TOKEN="eyJhbGciOiJIUzI1NiJ9..."

curl http://localhost:8080/api/bookings \
  -H "Authorization: Bearer $TOKEN"

# 3. Try without a token — should get 403
curl http://localhost:8080/api/bookings
```

---

## 10. Where each piece lives in the package layout

```
com.airline
├── security/
│   ├── JwtUtil.java                  ← token math, no HTTP knowledge
│   ├── JwtAuthenticationFilter.java  ← reads header, stamps context
│   └── SecurityConfig.java           ← the policy: who can do what
├── controller/
│   └── AuthController.java           ← POST /api/auth/login
└── service/
    └── UserService.java              ← gains authenticate() + password hashing
```

The `security/` package has no dependencies on `service/` or `repository/`.
`UserService` gains one method and one injected `PasswordEncoder` — nothing else changes.
Controllers stay exactly the same; `SecurityConfig` blocks unauthenticated requests before they arrive.