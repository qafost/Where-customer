# Backup / restore JSON format (version 2)

The app writes this from الكونتينرات ← طلّع نسخة, and reads it back from رجّع نسخة
(paste box, no file picker). Restore **replaces** the whole dataset.

```json
{
 "app": "container-finder",
 "version": 2,
 "numbers": [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13],
 "containers": [
  [],
  [],
  ["سمر جمال", "جوري احمد"],
  [],
  [], [], [], [], [], [], [], [], []
 ]
}
```

Rules
- `containers[i]` holds the names of the container numbered `numbers[i]`. The two arrays
  must be the same length and the same order.
- `numbers`: unique positive integers, one per container. Use the container numbers the
  app shows (1..13 unless some were deleted, which leaves gaps).
- At most 16 containers. Restore never leaves fewer than 13: it pads empty containers
  and numbers them after the highest one in the file.
- Names: plain strings, up to 80 characters. Duplicates inside one container are dropped
  on restore. Empty containers are allowed.
- At least one name must exist in the file or it is rejected as an invalid backup.
- Version 1 backups (`containers` only, no `numbers`) still import and get numbers 1..n.
