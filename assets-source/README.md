# Roach, tool and shop artwork

The common set uses the V2 artwork and V5.1 animation geometry. Keep the full
512 × 512 viewBox on every SVG. Do not trim transparent margins.

## Rig version 1

The runtime manifest lives in
`roachopia-desktop/src/main/resources/assets/roaches/common/rig.json`.
All points are absolute [x, y] pairs in design units, measured from the upper
left, with positive Y downward. Angles increase clockwise from the right.
Subtract the estimated forwardAngle from the desired heading. Scale by
defaultSize / designSize around origin. The default size is in logical pixels.

- Use the same pose for the outline pass and the subsequent color pass.
  Add extraStrokeWidth to the full stroke width, with round caps and joins.
- Paint legs, body, membranes (far then near), covers (far then near),
  antennae, head, eyes and mouth in that order. Faces have no outline pass.
- Hide membranes at rest. Each side has a separate transform around the
  shared wing pivot and reuses the same membrane artwork.
- Rotate antennae and expressions with the head. Scale the startled eyes
  around eyesPivot. One control point means quadratic, two mean cubic.
- Draw legs through root, joint and tip. Phase groups 0 and 1 alternate
  half a gait cycle apart.

## Texture mapping

PNG paths are relative to the manifest. Each color texture maps to the
same relative SVG under `roaches/common/`. The 256 × 256 exports
include separate `-outline.png` variants only where requested by the rig.
The two SVGs under `paths/` are editable references for procedural strokes.
Keep their coordinates in sync with the rig. They do not produce PNGs.

## Generate textures

Run from the repository root with JDK 17. The generator is a standalone
Maven project. The regular game build uses the committed PNG files.

```powershell
.\mvnw.cmd -f tools/asset-generator/pom.xml clean verify exec:exec
```

The generator replaces matching PNGs under the desktop resources directory.
Review the diff and remove obsolete outputs when renaming or deleting parts.
Commit the artwork and generated textures together. Only use trusted project
SVGs. Outlined components use paths with explicit numeric stroke-width values.

## Compatible part overrides

Place a variant beside `common`, keeping the same relative SVG names.
For example, use `roaches/red-wings/wings/cover-far.svg` and
`roaches/red-wings/wings/cover-near.svg`. These produce four files under
`assets/roaches/red-wings/wings/` including both outlines. No extra rig or
copies of unchanged parts are needed. Variants use the common pivots and
stroke settings. Only paths declared by the common rig are exported.
Selection and fallback to common parts belong to the future runtime loader.

## Tools and toolbar icons

The same generator command exports the square SVGs in `tools/` as transparent
256 x 256 PNGs. Keep the original viewBox, including negative origins and
padding. Tool outlines are already part of the source artwork.

The manifest is `roachopia-desktop/src/main/resources/assets/tools/visuals.json`.
Paths are relative to the tools directory. Each image has a matching SVG with
the same relative path and stem. Dimensions and pointer offsets use logical
pixels. Hotspots and rotation pivots use fractions of the complete image
from the top left. Place the hotspot at the pointer plus pointerOffset.
Positive rotation is clockwise in degrees. iconScale multiplies the toolbar
icon size independently of the canvas size. Collision and balance parameters
belong to the separate gameplay configuration.

To occlude carried items, mark the foreground geometry in the source SVG
with `data-foreground="true"` and register a sibling `-front.png` in the
foreground map. Draw the full texture, carried items, then the foreground
with the same placement as the full texture. Icons use the full image only.

## Shop artwork

The generator also exports the square shop/rochi.svg portrait and shop/lock.svg
icon to transparent 256 x 256 PNGs in the desktop assets/shop directory. Keep
the brand text separate from the portrait. The television, coin and product
images are shared with the toolbar. Locked products use a cached black copy
of the full tool image with unchanged alpha, so no silhouette files are needed.
