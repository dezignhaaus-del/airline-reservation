# Feature Flag Cleanup

Working document — update this file as flags are resolved. One row per flag in the inventory, one section per flag in the cleanup log.

---

## How to Decide a Flag is Ready to Remove

A flag is safe to clean up when ALL of these are true:

- [ ] The feature has been fully rolled out (100%) or permanently disabled
- [ ] No rollback plan requires the flag to still exist
- [ ] The flag has not changed value in the last 30 days
- [ ] QA / stakeholder has signed off on the permanent behaviour
- [ ] The flag is not referenced by any active A/B test or analytics event

If any box is unchecked, leave the flag alone and revisit next cycle.

---

## Flag Inventory

> Add a row here the moment a flag is introduced. Never let a flag exist without a row.

| Flag Name | Introduced | Owner | Default | Target State | Status | Ticket |
|---|---|---|---|---|---|---|
| `example.new-pricing-engine` | 2025-01-10 | @alice | `false` | REMOVE (enabled) | ✅ Done | #102 |
| _(add rows here)_ | | | | | | |

**Status values:** `Active` · `Ready to remove` · `✅ Done` · `🚫 Permanent`

> Mark a flag `🚫 Permanent` only if it controls environment-level config (e.g. maintenance mode). Everything else should eventually be `✅ Done`.

---

## Search Patterns

Run these before starting cleanup to find every reference to a flag.

```bash
# Replace MY_FLAG with the actual flag key
grep -rn "MY_FLAG" src/
grep -rn "featureFlag\|FeatureFlag\|feature_flag\|isEnabled\|flagEnabled" src/

# Find conditional blocks around a specific flag
grep -rn -A 5 -B 2 "MY_FLAG" src/
```

Common places flags hide:
- `@ConditionalOn*` annotations
- `if (featureFlags.isEnabled("..."))` blocks
- `application.properties` / `application.yml` entries
- Constants files or enums listing flag names
- Tests that mock or stub the flag service

---

## Cleanup Process (per flag)

Work through these steps in order. Do not skip ahead.

### 1. Confirm the permanent state
Note here which branch wins: **enabled path** or **disabled path**.

> Flag `___________` permanently = `enabled / disabled`

### 2. Find all references
```bash
grep -rn "FLAG_NAME" src/ > /tmp/flag-refs.txt
cat /tmp/flag-refs.txt
```
Count: **__ references** across **__ files**

### 3. Remove the flag check, keep the winning code

**Before:**
```java
if (featureFlags.isEnabled("new-pricing-engine")) {
    return newPricingStrategy.calculate(flight);
} else {
    return legacyPricingStrategy.calculate(flight);
}
```

**After (enabled path wins):**
```java
return newPricingStrategy.calculate(flight);
```

**After (disabled path wins):**
```java
return legacyPricingStrategy.calculate(flight);
```

### 4. Delete dead code
- Remove the losing branch entirely
- Delete any class or method that only existed to support the losing path
- Remove the flag key from any constants file or enum
- Remove the flag entry from `application.properties` / `application.yml`
- Delete any flag-specific config beans (`@ConditionalOn*`)

### 5. Update tests
- Delete tests that assert the disabled/removed behaviour
- Remove any `when(flagService.isEnabled(...)).thenReturn(...)` stubs
- Make sure existing tests still pass without the stub

### 6. Verify
```bash
mvn test
grep -rn "FLAG_NAME" src/   # should return zero results
```

### 7. Update the inventory
Change the flag's status to `✅ Done` in the table above.

---

## Cleanup Log

Record what you actually did for each flag. Future you will thank present you.

---

### `example.new-pricing-engine`
- **Date:** 2025-03-01
- **Permanent state:** enabled
- **Files changed:** `BookingService.java`, `application.properties`, `PricingConfig.java`
- **Dead code removed:** `LegacyPricingStrategy.java` (deleted), `LegacyPricingStrategyTest.java` (deleted)
- **Notes:** Legacy strategy had a known rounding bug — good riddance.

---

### _(next flag goes here)_
- **Date:**
- **Permanent state:**
- **Files changed:**
- **Dead code removed:**
- **Notes:**

---

## Common Mistakes

| Mistake | Why it hurts |
|---|---|
| Keeping the flag key as a constant "for documentation" | Future devs grep for it and think the flag is still live |
| Removing the check but leaving the dead branch | Dead code rots and confuses readers |
| Deleting tests without checking what they actually covered | You may lose coverage of the now-permanent path |
| Cleaning up a flag without updating the inventory | The next person has no idea whether it was intentional |
| Removing a flag that is still referenced by an analytics dashboard | Dashboards silently break; no one notices for weeks |