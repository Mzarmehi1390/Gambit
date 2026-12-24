# Third-party assets

Gambit ships two sets of artwork that come from established, professionally maintained
projects. Both are used unmodified; nothing was redrawn by hand.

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

## Fonts

No font files are bundled. The app uses the platform's own sans-serif, serif and monospace
families, which keeps the APK small and avoids a font licence.
