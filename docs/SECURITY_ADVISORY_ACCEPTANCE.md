# Security advisory acceptance: CVE-2026-137940 (Pillow)

**State:** temporary, narrowly scoped risk acceptance — not a claim that Pillow is patched.

**Reviewed:** 2026-12-28  
**Advisory:** GHSA-rr9w-vmjp-9cg9 / CVE-2026-137940  
**Affected dependency:** Pillow 13.0.0, installed transitively by `fastembed==0.10.0`.

## Why the scanner exception exists

The GitHub-reviewed advisory currently lists no patched PyPI release. The affected code is Pillow ImageMath integer division/modulo for signed 32-bit images. The documented failure requires an image in mode `I` containing INT32_MIN and an ImageMath divide or modulo operation with a -1 operand.

BITTU's current semantic embedding path constructs `fastembed.TextEmbedding` for text-only multilingual E5 retrieval. The repository does not import Pillow or Pillow ImageMath, does not use FastEmbed's image embedding API, and does not accept TIFF as a Knowledge Vault document format. Removing `python-pptx` from runtime dependencies already removed an unnecessary image-processing dependency, but FastEmbed still declares Pillow as a package dependency.

The application therefore does not invoke the vulnerable operation through its current code paths. This is an attack-surface assessment, not proof that the transitive package is patched or harmless in every future code path.

## CI treatment

The dependency audit continues to fail on every other reported vulnerability. It suppresses only `CVE-2026-137940` with an explicit `pip-audit --ignore-vuln` argument and a regression test that prevents BITTU source code from adding direct Pillow ImageMath usage or TIFF ingestion unnoticed.

## Removal criteria

Remove the ignore as soon as FastEmbed releases a dependency-compatible version that resolves to a patched Pillow release, or when BITTU changes its embedding stack. Do not add TIFF ingestion, Pillow ImageMath calls or FastEmbed image embeddings while this exception remains. Re-check the GitHub advisory before each release.

**Residual risk remains:** Pillow 13.0.0 is still installed and is still listed as affected by the advisory. The exception is limited to this currently unused code path so CI can continue enforcing all other dependency findings; it is not a permanent vulnerability fix.
