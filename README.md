# Media Rendition Plan

Plan responsive image builds before sending work to an encoder. Given the source dimensions and the sizes requested by layouts, the tool emits a deterministic build queue, shows which layouts can share a rendition, and flags exact-size crops that cannot be made without enlargement. It does not open, write, or upload any images.

## Run the demo

Requires Java 17 or later; no libraries are needed.

```sh
java MediaRenditionPlan.java examples/originals.tsv examples/requests.tsv
sh test.sh
```

In the demo, `mobile` and `tablet` share one 640×426 WebP. The 320×320 thumbnail is a separate center crop. The 1200×630 social card is skipped because its portrait source is only 400 pixels wide. Exit status 1 is expected for that demo.

## Inputs

Both UTF-8 manifests are tab-separated with a header and optional blank lines:

- Originals: `asset   width   height`
- Requests: `request   asset   mode   width   height   format`

Identifiers are case-sensitive and consist of up to 64 ASCII letters, digits, periods, underscores, or hyphens, starting with a letter or digit. Dimensions are integers from 1 to 100,000. Formats are `jpg`, `png`, `webp`, and `avif`. Supply dimensions after applying any source orientation metadata.

## Planning rules

- **Fit** scales proportionally to fit within both dimensions, rounding down to whole pixels (minimum 1 in either direction). The original size is retained when the box is larger.
- **Crop** requests exact output dimensions with a centered crop. If either requested dimension exceeds the original, it is skipped instead of enlarged. Matching source and target aspect ratios need no crop and can share a proportional output.
- **Reuse** applies when an asset, effective transform, exact output dimensions, and format all agree. Different output formats never share a rendition. The alphabetically first request owns each build.
- Output paths are suggestions. If you materialize them on a case-insensitive filesystem, use asset IDs that are distinct ignoring case. The plan does not choose quality, resampling, EXIF, or color-management settings; keep those consistent within a batch.

The output is TSV with one row per request. Queue only `BUILD` rows; `REUSE` rows point to the owner’s output. `SKIP` rows have no output. The process returns 0 when all requests are feasible, 1 when the plan includes skips, and 2 for malformed manifests or incorrect invocation. Malformed input never produces a partial plan.
