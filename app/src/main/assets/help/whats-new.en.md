# What's new
## 1.9.0
- Moving a layer or transforming a picture snaps its edges and center to the canvas's center lines and edges, and shows the line. It can also snap to other layers. Both switches are in the tool settings of Move layer and Transform; the distance is under Transform settings on the transform bar. Dragging a side or corner to scale snaps too.
- Resize canvas by dragging, in the Image menu, puts a frame with thirds on the canvas: drag its sides and corners, drag inside it to move it, or type the width and height. Shift keeps the proportions, Alt resizes from the center, the wheel and two fingers zoom the view, Enter applies and Esc cancels; without a keyboard, use the buttons on the bar.
- Hold a layer's thumbnail to see it large beside the list, and let go to close it; holding and then dragging still reorders. The Layer panel menu's Layer list display has two new switches: Zoom thumbnails to content, and Thumbnails on white.
- On large canvases, updating the thumbnails, the navigator and the greyscale window after each stroke is much quicker, and thumbnails have smoother edges.

## 1.8.1
- Fixed: on a layer with opacity, a blend mode, clipping or a mask, or in a folder, a line showed in full only once the pen was lifted; it now follows the pen all along. Smudge and liquify previews do too.
- On large and infinite canvases these layers now work out only what the pen touched in each frame, instead of checking the whole canvas.

## 1.8.0
- On an infinite or large canvas, a second layer no longer slows the pen down: the layers are shown as directly as a single one.
- Transform: the new Turn only the frame. With it on, the turn handle turns the box and leaves the picture; the sides and corners then scale along the box, so a slanted shape can be stretched along itself. Holding the ` key does the same for a moment.
- Greyscale preview, in the View menu, shows the canvas in greys to judge light and dark; the drawing, picked colours and exports stay as they are. The Window menu also has a Greyscale window, which shows the page in greys beside the coloured canvas. Both can go by the lightness you see or by luminance.
- The colour wheel has a third shape, even lightness: turning the hue leaves the lightness you see as it was. The shape button under the wheel switches. The colour sliders have a new set, LCH: lightness, chroma and hue.
- Vibrance, a new adjustment layer and filter, raises muted colours most, and vivid ones and skin less, without clipping.
- A layer's edge (Border effect, Edge) can lie outside, centred or inside; an inside edge does not make the shape larger.
- Preferences, Tools has a new switch that lets the eraser work while transparent pixels are locked.
- Turning the canvas with two fingers rests for a moment at even angles, then catches up with your fingers without a jump. The angle step, now also 22.5°, and the switch are in the Rotate tool.
- With the Rotate, Zoom, Hand or Move layer tool picked, the tool settings show that tool's own settings instead of the brush's.
- Edges and watercolor edges are smoother: slanted and round shapes no longer get steps, and translucent paint gets the same edge as opaque paint.
- Watercolor edge can deepen the paint's own colour instead of blackening it, and the paper texture has a new pigment settling setting.
- Gaussian blur, unsharp mask, glow and drop shadow spread exactly as far as asked; drop shadows of 1, 2 and 3 px no longer look the same.
- Artistic steps only the brightness, so colours keep their hue, and it no longer draws a line round the page.
- In a palette made from an image, small vivid areas get a swatch of their own.

## 1.7.1
- Infinite canvas: a brush of the same size stays as thick after the canvas grows, instead of getting thicker each time; so do erasers, smudge, liquify and brush textures.

## 1.7.0
- Faint brushes paint what they should: with an airbrush, a soft edge or a low density, the paint that many light passes add up to is no longer too pale, and soft edges are no longer too narrow. A brush set very faint paints darker than before; lower its density if that is too much.
- Quick curves are round: the pen's positions are joined by a smooth curve, without corners.
- With a high stabilizer level, the line goes on to the pen's tip when the pen rests.
- With opacity turned down, erasers with a tip image and brushes on a layer with locked opacity stay within that opacity for the whole stroke; going over the same place used to build up past it.

## 1.6.0
- Smudge and blur are new: the colour follows the pen, pressure sets how strong, and a fast stroke gives the same result as a slow one. Tool property has five edges; Smudge can lay colour as it goes, with a pressure below which it only smudges; Blur has a blur width.
- Liquify: a harder brush now works at full force from the middle nearly to its rim, and small brushes bend more smoothly. Hardness is in the Liquify panel. Working over the same place again no longer leaves holes, hard edges or fine white lines. A long push carries the picture all the way; twirl, pinch and expand start at once, go on while the pen rests and are equally fast on every device; thin lines stay whole when pinched.
- Gradient: a drag no longer paints at once. Change colours, shape and options and watch the result, drag again to move the nearer end, then choose Apply gradient or press Enter; Esc cancels. Applied gradients and shapes can now be undone. A diamond gradient is sharp at any size. New S curve option, and Drawing color to background color and Drawing color to transparent follow the current colours.
- Fill: with a selection, only the area you tap inside it fills, no longer the whole selection, and a tap outside it does nothing. New options Ignore filled areas, where paint in the drawing colour is no edge, so a fill can be completed, and Detect through the selection. Enclose and fill and the leftover pen fill again on ordinary pages.
- Ignore what is selected, for the magic wand and the lassos, now does what it says: turned on, a selected area no longer stops a new one; turned off, it does.
- Transform: the new Lattice mode, a choice of divisions for mesh and lattice, Keep line width for shapes, and cover or blend where a fold overlaps. The Edit menu has Copy selection. Made smaller, a selection or the whole canvas keeps its thin lines, and a big picture bends in smooth curves.
- Two new basic brushes, Ball Pen and Pixel Pen. The everyday eraser's size and density follow pressure, and Effect Pen and Scatter start from new settings.
- Infinite canvas: the picture is no longer stretched when the canvas grows, strokes from before can still be undone and redone, and every one of several quick strokes is saved.

## 1.5.0
- The infinite canvas stays smooth: brushes no longer lag on a big canvas, on filled areas, with translucent layers or zoomed out, and a canvas that grows no longer runs out of memory and closes the app.
- Pick a tool and its sub tools appear as icons at the top of Tool property: one tap switches. Rest the pen or mouse on an icon, or hold it with a finger, to see its name. Shape no longer opens a dialog first.
- The selection tool is now four buttons, Marquee, Lasso, Magic wand and Selection pen, and each remembers the sub tool it was last on.
- Marquee: the transform modes, flips and turns are in its panel, and dragging inside the selection moves what is selected.
- Lasso: the new Polygon + freehand places a corner with a tap and draws freehand with a drag; a double tap closes it. Anti-aliasing can be turned off, and Select enclosed areas takes only what the lines inside the lasso close off.
- Magic wand: two more modes, Transparent area (soft lines) and Drawn area, plus Fewer tiny misses, Expand width and Ignore what is selected. Each tap adds to the selection or takes away from it.
- Expand and Shrink show the result while you adjust them. New commands expand or shrink by 1 pixel and paste without deselecting, and a view bar button shows or hides the selection outline.
- New canvas sizes: 1000 × 1000, 1500 × 1500, and at 300 dpi A4 and 4000 × 3000.

## 1.4.5
- The message about notebooks that could not be read now lists them and says why, and each can be exported or deleted permanently. Later, View in Trash opens the same list.
- Once no unreadable notebook is left, Inkloom again clears pictures and ink nothing uses, so deleting notebooks frees their space.

## 1.4.4
- Trash: Select now lets you choose folders and notebooks together, select all of them at once, and restore them or delete them permanently. Inkloom asks before it deletes, because this cannot be undone.
- The library's actions for selected notebooks are icons; rest the pen or mouse on one, or hold it with a finger, to see its name.
- The message about a notebook that could not be read has a "Don't remind me again" box. If another notebook cannot be read later, Inkloom still tells you.

## 1.4.3
- The brush panel now uses icons for its actions: new category, move, copy, remove and export for selected brushes, plus the category menu, the brushes menu and Add brush. Rest the pen or mouse on an icon, or hold it with a finger, to see its name.
- Favorite brushes and Import brushes above a notebook are icons too.

## 1.4.2
- Imported .sut and .sutg brushes look much closer to the original. Tips and paper textures now come from the full-size images in the file instead of small previews, and a texture keeps its size and place however large the brush is.
- Pressure, tilt and speed graphs are read the way they were drawn. Some brushes had no pressure at all or changed abruptly; they now respond as they should. Faster strokes get thinner, not thicker.
- Spray brushes use their own tip images at the right particle size, and coloured tips paint in their own colours.
- Brushes whose size follows tilt are no longer too thin to see when you draw with a finger or a mouse.
- Brushes you imported before are updated by themselves, with no need to import them again. Settings you changed are kept.
- Pale, see-through tips are no longer drawn too faintly, and some good brushes are no longer refused at import.
- Blending brushes that only move colour no longer leave a spot of the drawing colour where a stroke starts, and no longer darken see-through paint they pass over.
- The two-column layout no longer shows the brush size dots at the bottom. The brush list has that space and shows more brushes at once. To get the dots back, open Brush Size in the Window menu.
- Undo pressed right after a stroke with a large brush no longer closes the app. Undo pressed while you are drawing drops only that stroke.

## 1.4.1
- When you delete a brush category, tick a box to delete the brushes in it too. Leave it unticked and only the category goes, as before. Brushes that are also in another category, and Inkloom's own, are never deleted.
- The files and images of deleted brushes are now removed when you return to the Library, which frees their space. Files left by brushes deleted in earlier versions go too. Anything another brush or a line in your files still uses stays.

## 1.4.0
- Import .sutg sub tool groups: the whole group goes into a category of the same name, in its own order and with its own names.
- Import a group again after adding brushes to it, and only the new or changed ones are added, with no duplicates.
- Importing several brush files shows how far it is, and can be stopped part way.
- Blending brushes and round brushes with a paper texture used to fail to import, and now come in. When a brush cannot be imported, the message names it.
- Brushes with a fine, sparse tip and Anti-aliasing set to None or Weak broke up or drew nothing at small sizes. They now paint at small sizes too.

## 1.3.1
- Hold a button on the pen to erase, and let go to return to the tool you had. The third button of three-button pens, such as the Wacom Pro Pen 3D, did nothing before; it now works and erases by default. Change it in Settings > Shortcuts.
- The second pen button now picks a colour while held. If yours was still set to the old default, Lasso, it changes over; you can set it back in the same place.
- The colour scratch pad paints with your current brush at its own size, so colours mix and carry as they do on the canvas. The eraser, eyedropper, blend tool and pen buttons work on it too.
- The mixing board's brush picks up the colours it passes and carries them along, so going back and forth blends them.

## 1.3.0
- Tap Continue in the library to return to the last notebook and page you opened. Start a note, import a PDF or image, or open an Idea canvas from the home screen. Other formats are under More creations.
- Import and favorite .sut brushes in the notebook toolbar to use them across notebooks.
- Switch between Simple and Professional while keeping your page, layer, brush, zoom, canvas center and undo history.
- Draw polylines and continuous curves with a brush on a vector layer. Your points stay editable. Use Correct line to adjust local pressure, line width and color.
- Upgrading from 1.1.0 also brings the brush shapes and textures, mixing improvements, selection pen and eraser, wand and bucket settings, and Transform panel from 1.2.0.

## 1.2.0
- Brush Shape and Texture menus with Strength and Scale: bleed, grain, ragged and speckle shapes; paper, canvas, watercolour paper, grain, halftone and hatching textures, or your own image. Texture depth can follow pen pressure.
- Paint mixing is closer to classic painting apps: Normal and Vivid pick up the colour under the brush, water thins only the paint, Keep opacity builds up along a stroke, brushes and watercolours take up colour differently, and Blending by pressure keeps the set blending at a full press.
- Layer blend modes such as Hard Light, Overlay, Hue and Saturation give the expected colours.
- Selection pen and selection eraser paint a selection with a brush, with hardness, size, density and pen pressure.
- Magic wand and bucket share their settings: sampling mode, tolerance, leak prevention up to 100 px, sampling source and anti-aliasing. The wand no longer crashes on some tablets.
- A Transform panel in the tool column: free transform, scale, distort and rotate, flips, 90° turns and resampling for dragging, preview and OK, with Lanczos added. On an infinite canvas the page grows to keep what moves past its edge.
- Selections on the largest infinite canvases no longer run out of memory, and library backups carry every image a brush uses.

## 1.1.0
- A new two-column workspace: tools, colour, brushes and layers sit in seamless columns in every painting editor, and a menu bar gathers preferences, pen pressure, shortcuts and other settings.
- Canvas tabs: a strip under the canvas switches between open canvases and shows memory and disk use.
- Brushes: colour blending, stabiliser levels and detailed settings; sizes up to 5000 px with a ×0.1–×50 multiplier; a new binary pen and eraser.
- One brush tree: Basic, your own categories and My brushes, with sub-categories up to five levels; long-press to select several brushes and make a category, move, copy or export a brush pack; imported brushes and folders land in the open category; earlier categories carry over automatically.
- Basic gains a set of everyday brushes: pencil, airbrush, brush, watercolour, marker, eraser, blur and smudge, effect, scatter and binary; the older brushes of the same kinds move to Basic › More.
- Infinite canvas: pick it when creating a canvas, and the page grows in every direction as you paint near an edge; export crops to the drawn area.
- New canvas from an image: pick an image or use one on the clipboard, and it becomes an editable background layer.
- A compact layer palette with clipping, transparent-pixel lock and selection source, plus texture and watercolour edge layer effects.
- Colour column: the wheel can fold away, with an intermediate colour bar and a colour scratch pad kept with each file; the mixing board mixes by pen pressure and the pad erases with the eraser.
- Big files are steadier: large brushes, filters and many-layer files no longer run out of memory, and files with many layers open in the background without freezing the screen.

## 1.0.2
- File imports can be cancelled without an error; Inkloom files open in the background and are recognised by content.
- An exported Inkloom file holds only its document, not the whole brush library.
- Deleting permanently asks first, and folders in Trash can be deleted permanently.
- Merged layers keep the upper layers' rulers; colour sets can be moved up and down.

## 1.0.1
- Opening, docking or closing palettes no longer changes the zoom.
- A tap away from a held line, curve or circle ends its editing without painting a dot.
- Fill, selection and auto select work in the page's own pixels, so one-pixel lines hold on pages of any size.
- Comic covers stay at both ends and follow the cover layout; fixes to text, rulers, page objects, colour sets and the library.

## 1.0.0
- Drawing tools, layers, dockable palettes and keyboard shortcuts, with .clip, PSD/PSB, ORA, TIFF and PDF in and out.
- File objects link .clip, PSD and Inkloom files and update when the file changes.
- Print with actual size, scaled or fit to paper, with crop marks and colour as export.
- Workspaces can be registered as materials; the Item Bank keeps registered tools, colours and workspaces.
