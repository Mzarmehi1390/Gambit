# Third-party assets

Gambit ships artwork that comes from established, professionally maintained projects,
plus one converted 3D piece mesh. Nothing was redrawn by hand.

## Interface icons — Lucide

`app/src/main/res/drawable/ic_*.xml`

- Library: [Lucide](https://lucide.dev) — a community icon set of 1500+ consistent 24px
  stroke icons.
- Files used: `plus`, `minus`, `undo-2`, `lightbulb`, `arrow-up-down`, `flag`, `settings-2`,
  `puzzle`, `save`, `library`, `arrow-left`, `chevron-left`, `chevron-right`, `box`,
  `play`, `pause`, `more-horizontal`.
- Converted from the official SVG sources to Android vector drawables: the `d` attributes,
  stroke width (2), round caps and round joins are unchanged. Only the stroke colour is
  fixed to white so the drawable can be tinted at runtime; `circle` and `rect` elements
  became the equivalent path commands, and the four filled dots of `palette` keep their
  fill.
- Licence: ISC. https://github.com/lucide-icons/lucide/blob/main/LICENSE

Every interface icon in the app comes from this one family, so weight, corner radius and
optical size stay consistent. The launch mark (`ic_gambit_mark`) is the app's own emblem,
shared with `ic_launcher`.

## Chess pieces — Cburnett Staunton set

`app/src/main/res/drawable/piece_*.xml`

- Set: "Chess pieces" by Colin M.L. Burnett, the Staunton set used by Wikipedia and Lichess.
- Source: https://commons.wikimedia.org/wiki/Category:SVG_chess_pieces
- Files used: `Chess_{p,n,b,r,q,k}{l,d}t45.svg` (twelve pieces).
- Converted from the official SVG sources to Android vector drawables. Path data is copied
  verbatim; group fills, strokes and the two small translations in the rook, bishop and
  knight files are applied per path or as a `<group>` translation. The knight's second eye
  is a rotated ellipse whose centre is invariant under its transform, so it is drawn
  unrotated at the same position.
- Licence: CC BY-SA 3.0. https://creativecommons.org/licenses/by-sa/3.0/

The piece artwork stays under CC BY-SA 3.0 and is attributed here and in the app's
Settings screen; the surrounding application code is not a derivative of it.

The Settings screen offers two renderings of this one set: *Classic* draws the files as
they are, *Soft* applies a colour matrix (a contrast lift) when the piece is rasterised.
No shape is redrawn or replaced.

## 3D knight mesh — Staunton-Pieces

`app/src/main/resources/knight.bin`

- Set: [clarkerubber/Staunton-Pieces](https://github.com/clarkerubber/Staunton-Pieces)
- Source file: `Source/Staunton/Knight/Knight.STL`
- Converted to a compact mesh with welded vertices, smooth vertex normals and 16-bit
  indices, scaled to the board's piece units and facing the board's forward direction.
- Licence: MIT.

```
The MIT License (MIT)

Copyright (c) 2014 clarkerubber

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Fonts

No font files are bundled. The app uses the platform's own sans-serif, serif and monospace
families, which keeps the APK small and avoids a font licence.
