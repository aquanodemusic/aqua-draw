# AquaDraw

AquaDraw is a simple but versatile drawing app for Android 11 and newer and for Windows 10 and newer, with an infinite canvas, so you never reach an edge while you draw. It contains 99 brushes from ballpoint pens to clouds, grass, foliage, impasto and screentones. Image import, Filters, Deform brushes, Gradients, Alpha Masks, Lasso Editing, animated watercolor brushes, a 3d pose mannequin, an anime face helper and randomly generatable 3d scenes give you great creative freedom.

AquaDraw borrows a few brushes and effects from tools such as the similarly Open Source [Krita Drawing App](https://github.com/kde/krita), see credits below.

It never collects any data and never connects to the internet - it needs no user licenses and simply works. It saves your drawing while you work, can export any region you like and supports the PSD file format to export all layers. It comes with three example paintings in the gallery accessible in the top left.

<p align="center">
  <img src="examples/brushes.jpg" width="32%" alt="Strokes of several pens above the Pressure page, where a curve sets how wide a pen gets">
  <img src="examples/poses%20and%20perspectives.jpg" width="32%" alt="Perspective lines with vanishing points above the ready poses of the 3D mannequin">
  <img src="examples/scenery_preset.jpg" width="32%" alt="A flooded hall in 3D above the View page of the sceneries">
</p>

## Drawing

### The canvas

The canvas is infinite and only the areas you paint take up space, so a drawing can grow in any direction at any time. You move, zoom and turn it with two fingers. A tap with two fingers undoes your last step and a tap with three fingers redoes it.

The percentage button at the top straightens a turned canvas, returns to 100 % with the next tap, and shows the whole drawing when you hold it. The last button in the top left hides all the others, so that you see only your drawing, an undo button and the way back.

### Pen and fingers

AquaDraw feels the pressure and tilt of your pen (e.g. Samsung S Pen) and ignores a hand that rests on the screen. The button on your pen erases while you hold it, and so does the back end of a pen that has an eraser there. The hand button in the top right decides whether your fingers draw or only move the canvas.

### Panels of any size

You can pull every panel to another size, so it only covers as much of your drawing as you like. A corner makes everything in the panel smaller or larger. The upper and lower edge hide a part of it, which you reach with a scroll bar at the right, and the left and right edge do the same with a scroll bar at the bottom. The panel with the pens shows more rows when you pull it higher. AquaDraw remembers the size of each panel, and two quick taps on an edge bring back the usual one.

The small bar at the top of a panel moves it anywhere on the screen, which is most useful on a wide one. From then on all panels open there, and the panels for pens, colors, layers, Fill, the Lasso and the line smoother stay open while you draw. You can also push a panel out of the screen to the left, to the right or at the bottom until only a fifth of it is left. It keeps its size, and a tap on that strip or on its button brings it back. Two taps on the bar bring the panel back to its usual place and size, and it also snaps back when you drop it close to where it was.

### The pens

AquaDraw contains 99 pens. The slim bar above them jumps to the different kinds, and the magnifier at its beginning opens a search. It finds pens by their name (e.g. watercolor), by their kind (e.g. nature) and by similar words (e.g. leaf). While you search, a tap on a kind shows only pens of that kind.

- **Lines:** Ballpoint, Round, Pencil, Soft pencil, Fineliner, Liquid liner, Ink brush, Calligraphy, Marker, Glossy, Hair and Drips are made for sketches, outlines and lettering. Soft pencil leaves slanted flecks of lead, and Liquid liner lays a dense line with a torn edge that gets wider and darker the harder you press.
- **Paint:** Watercolor, Flowing watercolor, Watercolor brush, Soft watercolor, Water stains, Splashes, Dry brush, Oil paint, Canvas oil, Crayon, Airbrush, Spray, Sprinkles, Glow, Watercolor blots, Water paint and Smoke are made for color. Watercolor brush lays pale veils with one soft and one clear edge, and it ends in a point when you lift the pen. Soft watercolor gathers its pigment in dark lines where the water dried last, Water stains and Splashes lay transparent spots over each other, and Canvas oil catches on the threads of the canvas. Glow starts dark and gets brighter the more you paint over the same place, until it is white.
- **Chalk and bristles:** Chalk, Soft pastel, Charcoal, Graphite stick, Dry roller, Dry creases and four kinds of bristles (Flat, Round, Glazing and Scratchy) leave the grain of the paper and the hairs of the brush visible.
- **Thick and wet paint:** Thick paint, Impasto, Rake and Rocks lay paint so thick that light and shade show on it. Wet paint and Wet bristles mix your color with whatever is already there, and Blender only mixes.
- **Manga:** Screentone lays dots, lines or sand that always fit together, however often you lift the pen. Hatching draws lines side by side, and they cross when you press harder. Lasso fill fills the outline you draw, and Sketch threads connects your lines with fine threads.
- **Nature:** Cloud, Billows, Grass, Foliage, Tree crown, Palm leaf, Vines, Trunk, Fruit, Ripples, Water light, Surf, Wind, Wild grass, Turf, Herbs, Bamboo leaves, Undergrowth, Dotted foliage, Distant mountains and Snow paint a whole motif with a single stroke. Billows paints large sunlit summer clouds, Vines lets ivy and kudzu grow along the stroke and hang down from it, Tree crown heaps up leaves that are light above and dark below, Water light draws the bright net that the sun throws into shallow water, and Surf lays foam along a beach.
- **Surfaces:** Paper, Concrete, Weathered, Corrugated iron, Windows, Bricks, Worn stone, Crags, Scraped rock, Crackles, Cracks and Scales are made for walls, buildings and rocks. Concrete either follows your pen freely or lays rectangular blocks, Weathered covers a wall with the scraps of old paint, Corrugated iron lays rusty sheets that overlap like on a roof, and Windows can also paint rows of balconies.
- **Small things:** Scatter spreads dots, hearts, blossoms or birds, Bokeh spreads circles, squares or hexagons, and Bubbles spreads bubbles. Paint splats, Hearts, Sparkles, Mecha parts, Rounded shapes and Spikes do what their names say.
- **Changes:** Smudge and Deform work on paint that is already there, Reflection mirrors your drawing below a waterline, and Clone copies another part of your drawing.
- **Effects:** Filter paints any of the filters below, either one of AquaDraw's own or one of Krita's "G'MIC" Filters. Blur softens what is there. Enhance changes the hue, saturation or brightness of whatever you paint over by -10, -5, +5 or +10 %, and every further stroke adds another step.

The Pressure page sets how wide a pen is at the lightest touch and at full pressure, both in pixels, and the curve between them sets how quickly it grows. Every pen keeps its own size, opacity and pressure curve, and most pens also have a softness and a color mixing mode (e.g. Multiply or Screen). You can save a pen with all its settings as a preset and choose the one AquaDraw starts with.

### Watercolor that runs

Flowing watercolor is a small simulation of water on paper. The paint spreads, gathers at its edges and goes on running for some seconds after you lift the pen. Where it touches other paint, that paint dissolves and both run into each other, so blue and yellow become green. "How far it runs" sets how much water there is, and "Only into wet paint" leaves everything alone that was not painted with this pen before. As soon as you do something else, the paint stays as it is (e.g. when pressing undo/redo).

Water holds together, so the outline is smooth and round by itself. "Frilly edge" makes it as ragged as on rough paper. "Graininess" sets how much of the paper shows in the paint, down to perfectly smooth water at 0 %, and "Grain size" how coarse that paper is.

The useful detail is that **every pen that paints can do this.** Switch on "Runs like watercolor" in its settings, and foliage, oil paint, a ballpoint pen or a mix of two pens gets wet and dissolves with the same four sliders. It is off by default because it takes more computing time, and it is saved with your presets.

### Two pens in one

The Mix page adds a second pen to the one you are using. "How much" sets how strongly it acts, and "Width" sets how wide it is compared with the first one. Every pen on this page shows how the two look together, and next to the sliders is a small field to try them.

- **Smudge, Blur, Deform, Enhance, Filter and the wet pens** work on what the first pen paints, while you paint it. Foliage with Smudge becomes smeared leaves, and with Deform the leaves turn into feathers.
- **All other pens** lend the first one their texture and their outline. Round with Oil paint gets the marks of the bristles, and at 100 % Round with Foliage only paints where there are leaves.

The second pen only touches fresh paint, so whatever is already on the layer stays as it is. A mix belongs to the pen, goes into a preset with it, and "Alone" takes the second pen away again.

### A steady hand

The smoother removes the trembling the screen records from minute pentip movements, and it works in three ways. Average evens out the line, Inertia gives the pen weight, and String pulls the line along behind the pen like a thread. You can choose one of these at a time.

The switch "Shape recognition" in the smoother panel is off by default. If you turn it on and hold the pen still at the end of a stroke, AquaDraw turns the stroke into a clean line, arc, circle, oval or polygon. You can then resize this shape before you lift the pen.

## Filters

### For a layer or a selection

The last page behind the button for perspective opens 24 filters, and so do the two lenses in the Layers panel and in the Lasso panel, e.g. Blur, Lens blur, Sharpen, Soft glow, Levels, Posterize, Oil painting, Halftone, Find outlines, Emboss, Outline and Drop shadow. A tap shows the filter on your layer right away, or only on what is selected, and the sliders change it while you watch. Meanwhile your fingers move the canvas.

### Painted with a pen

The two lenses above the pens choose the Filter pen and show all filters by name, those of G'MIC on a second page. The effect then only appears where you paint, and several strokes always fit together.

"Paint it in" does the same with a filter you have last tried on a whole layer: it takes it off the layer again and puts it into the pen.

### G'MIC

The second page holds 373 more filters from [G'MIC](https://gmic.eu), the collection that also comes with Krita and GIMP. You find them by folder or with the search, and "Paint it in" works with them as well. They look at the picture as a whole, so they take a moment and work on up to four megapixels at once: zoom in or select a part if a drawing is larger. G'MIC needs a phone with a 64-bit ARM processor, which almost every current phone has. Filters that need the internet, a second layer or a window of their own are left out as AquaDraw stays completely offline and reliable.

## Color

### Choosing a color

You can choose a color from a wheel or a palette, enter it as a hexadecimal number, or pick it from your drawing with the eyedropper. The last eight colors you used stay within reach. You can also change the color of the app itself.

### Fill and gradients

Fill colors an area up to its outlines, even if these outlines have small openings. The Gaps slider sets how large an opening may be before the color runs out of it.

A gradient can fill a single area, have a layer of its own or lie behind the whole drawing as a sky. Eight skies are ready to use, e.g. Morning, Sunset and Night.

### Lasso

The lasso is arguably the most important tool for drawing, it keeps what you draw inside a boundary, perfect for coloring in patches.

The Lasso selects a part of your drawing, and every pen then stays inside this selection. You can draw the selection freely, as a rectangle or as an oval, or you can use the fourth shape and simply tap an area inside your outlines. A moving dashed line shows you exactly what is selected.

If the dashed line spills out of the area, there is an opening in the outline. In this case, undo the step, raise the Gaps slider and tap the area again. You can also move, recolor, invert or clear a selection or copy it to a new layer. The ✕ button removes the selection when you are done.

## Layers

### Working with layers

The Layers button in the top right shows all the layers of your drawing. You can add, name, duplicate, hide, lock, merge, delete and reorder them. Each layer has its own opacity and one of 17 blend modes.

### Changing colors

You can change the hue, saturation, brightness and contrast of a layer or of a selection. The page Duochrome replaces all colors with two of your choice, one for everything dark and one for everything light. Enhance pulls pale tones apart until they reach both colors, so that a sketch in white and light gray becomes black and white. Balance moves the middle between the two colors, and Hardness makes the passage between them shorter.

### Paper

The paper lies below all layers and can have any color or be transparent. A checkerboard pattern shows you where a transparent paper is empty, and these areas also stay empty when you export a PNG. The paper can also have a texture, and you can set how strong its crinkle is and how large its grain is. The Paper pen has the same two settings, so that you can paint this texture only where you want it.

### Alpha masks

The bent arrow clips a layer to the layer below it, so that your paint is only visible where the lower layer has paint. This is ideal for shading and light, because you can change or erase them later without touching the colors.

The checkerboard locks the transparency of a layer, so that you can only recolor what is already painted on it. On an empty layer this means that nothing can be painted at all.

## Drawing aids

### Perspective and mirrors

You can draw with one, two or three vanishing points and drag each of them to where you need it. If Snap is on, your strokes follow the perspective lines, which is very useful for buildings and rooms.

AquaDraw can also repeat every stroke on the other side of a mirror line, in four quarters, in a kaleidoscope with 2 to 24 sectors or below a waterline.

### Spiral Drawer 

The Spiral page draws figures that repeat inside themselves. You drag open a rectangle, a polygon with 3 to 12 corners or a circle, or you draw any line by hand, and AquaDraw adds up to 100 copies with the pen you are using. The corners of each copy slide along the sides of the copy before, or each copy is turned by a set angle and made smaller. You choose the color of the first copy and the color of the last copy, and the copies in between form a gradient. Blur start and Blur end work the same way. The copies can be lines, filled areas or both, their corners can be rounded or joined, their lines can get thinner, and they can wander to a point that you place on the canvas. The dice button sets up a new spiral at random. You can use it together with the kaleidoscope by placing a spiral drawer dot on the canvas and then going to the kaleidoscope drawer.

### Pose mannequin

The 3D mannequin can be a woman or a man and comes with 35 ready poses. You can pull its hands, feet, elbows, knees, head and hips into any other pose, choose between four hand shapes and change its height, legs, head, fat and muscle. There are also 78 mannequins drawn as outlines, 24 of them show only the upper body.

A mannequin lies over your drawing as a guide, and you can turn it into a layer of lines.

### Anime faces

The Face page puts an anime head over your drawing. You turn it with your pen or finger, and the two dots below it move it and change its size. A girl, a boy, a child and two grown-ups are there to begin with. With 18 sliders you change the eyes, brows, chin, jaw, cheeks, nose, mouth, skull, ears and neck, e.g. how wide the chin and how long the neck is.

There are 13 moods and mouth shapes, and you decide where the eyes look and how far they are closed. The thirds of the face, the ball of the skull and a box optionally show how the head is built, each in its own color, and you choose from where the light falls. Like a mannequin, the head never becomes part of your picture unless you turn it into a layer of lines.

## Scenery

AquaDraw's sceneries are inspired by artists like pranetoid, whose derelict yet blooming landscapes depict a certain calmness of nature taking over again. I like these very much, and added a tropical twist to it.

### Finding a place

AquaDraw can invent whole landscapes and paint them for you. The Layers panel has a button with a palm and a building, which opens a window into a place that nobody has seen before. You can choose between beaches, lagoons, the Water City, Lived-In Halls, Greenery, island mountains, flooded cities, overgrown streets, plains, abstract white fields, hills, a single ruin and a sky of clouds.

The Beach is painted with nothing but the pens of AquaDraw. Every cloud, wave and leaf is a stroke, from the sky to the palm in front, and every new beach has other clouds, trees, huts and shores.

Water City, Lived-In Halls and Greenery are made of painted pictures, which are taken apart into sky, clouds, water, buildings, steel and leaves. In the Water City, mossy houses stand in clear blue water that mirrors them and the clouds. Lived-In Halls are three flooded halls: one of cyan steel, one with a gallery behind large leaves, and a greenhouse with tarps stretched over a pool. Greenery is a concrete terrace above the ocean, where ferns and large leaves grow between beds of earth.

The first places of each kind show these pictures as they were painted. The dice then arranges everything anew: it builds other cities from the houses, lets the Water City appear in the sea behind Greenery, lets leaves from one picture grow into another, and changes the clouds, the shadows and the side from which you look.

The dice shows you another place of the same kind, and "Surprise me" shuffles everything at once. You look around by dragging with one finger, go closer by pinching, and tilt the picture by twisting two fingers. The handles of the frame change its size and shape.

### Standing in the halls in 3D

Lived-In Halls can also be built as real 3D models, with columns, beams, decks, stairs, huts, boats, cloths and plants, and a new one is built every time. There are docks with a ship and a crane, halls with wide decks on two floors, and greenhouses with a round glass roof. Their surfaces are cut out of the painted halls, so steel, concrete and walls keep their brush strokes. The sun throws the shadows of beams and leaves, and the water mirrors everything that stands above it.

The dice shows either one of the painted halls or a built one, and both are equally likely. The switch "Stand inside in 3D" on the View page decides this by hand. You drag with one finger to look around and pinch to zoom in. The sliders on the View page let you walk up to 42 meters ahead, stand up to 11 meters above the water and turn all the way round. The plants have a layer of their own, and Overgrowth sets how many there are.

### Colors

The Color page gives every part of a scenery a color of its own: sunlight, shadows, sky, clouds, concrete, steel, foliage, grass and moss, water, fog, earth and flowers. Tap a part and choose one of the suggested colors, take the color of your pen, or mix one with the three sliders. The lighter and darker shades of that part follow by themselves, so that foliage in autumn orange still has orange light and brown shadows.

"Everything" changes the warmth, richness, brightness and contrast of the whole picture. "As painted" brings the original colors back at any time.

### Light, air and plants

"As painted" shows every place in the colors that suit it best, and seven more moods have their own light and colors, from Aqua and Noon to Evening and Storm. The View page sets where the sun stands and how high, or turns the three painted places into their mirror image. A painted place always ends at the edges of its picture, unless you switch on "Tile beyond the edges", which repeats it as its own mirror image. You can set how ruined the buildings are and how much grows on them, and in the Water City also how glossy the walls are. The fog has a strength, a distance at which it begins and a height, and there is also mist between the buildings, sunbeams and five kinds of clouds.

### Painting it

The green button paints the scenery onto new layers, from the sky in the back to the birds in the front. Sunlight and fog get their own layers for each distance, so that you can weaken, recolor or hide them later. You can also paint your own things between the buildings, because near and far objects are on different layers. The large leaves that frame Lived-In Halls and Greenery have a layer of their own, which you can hide if you want to see everything behind them.

The three vanishing points in Perspective are placed so that they match the buildings, if perspective was off before. Tap 3 and turn on Snap, and your own strokes will follow the walls.

## Text and images

### Adding them

You can add text in six typefaces and make it bold or italic. The button A⁺ loads your own fonts from .ttf, .otf and .ttc files, or from the .zip that font sites hand out. They stay in AquaDraw until you remove them there.

You can import images with the built-in image browser, with the file picker of your device or by sharing them from another app. The built-in browser needs the "All files access" permission. This is the only permission AquaDraw ever asks for, and everything else works without it.

Every image gets a locked layer of its own, and you go on drawing on the layer above it. So you can always hide, move or remove the image later without losing what you have drawn. If you want to draw into the image itself, unlock its layer.

### Transforming them

You can move, scale, stretch, turn and flip any text, image, selection or layer. You can also pull each of the four corners on its own to fit it into a perspective, or turn it in 3D space.

## Gallery and export

### Gallery

The gallery opens with the first button in the top left. You can start a new drawing there and open, rename, duplicate or delete your existing ones.

### Export

The crop button in the top right lays a frame over your drawing, and AquaDraw exports exactly the region inside it. The frame can have any shape or a fixed one (e.g. 16:9 or A4), and you can set the size of the file in pixels.

JPG makes small files, PNG can keep a transparent background, and PSD keeps all your layers with their blend modes and clipping. You can share the file directly or save it on your device. Images are saved in `Pictures/AquaDraw` and PSD files in `Download/AquaDraw`.

## AquaDraw on Windows

`AquaDraw.exe` is one file that runs on 64-bit Windows 10 and 11 without being installed. You can keep it wherever you like. Your drawings and settings are in `AppData/Roaming/AquaDraw` in your user folder, so they stay when you move the file or exchange it for a newer one.

The first start takes a few seconds longer. Windows can only load Java and the graphics library from real files, so the program lays them down once in `AppData/Local/AquaDraw`. You can delete that folder at any time, and the next start makes it again.

A pen draws with pressure and tilt, its other end and its side button erase, and the mouse draws with full pressure. Two fingers move, zoom and turn the canvas. With a mouse, the wheel zooms, and you move the canvas with the right or the middle button, or with the space bar held down.

- **Ctrl+Z** undoes a step, **Ctrl+Y** or **Ctrl+Shift+Z** redoes it.
- **B**, **E**, **G**, **L**, **T** and **I** choose the pen, the eraser, Fill, the Lasso, Text and the eyedropper. **[** and **]** change the width of the pen.
- **F11** fills the whole screen, and **Esc** closes what is open.

You can drop pictures and fonts onto the window. If something goes wrong, `log.txt` next to your drawings says what happened.

## The example paintings

The three paintings are called Flooded hall, Water City and Florist by the sea. Each one has a background and a foreground, and both are built from the same four layers. The flat **colors** lie at the bottom, **shading** and **light** are clipped to them, and the **outlines** lie on top. The glow for the whole painting has its own layer above everything else.

## For developers

### Building and testing

AquaDraw is written in Kotlin and uses no runtime libraries other than the one of Kotlin itself. Only G'MIC is written in C++ and lies ready for use in `app/src/main/jniLibs`. You need JDK 17 or newer and the Android SDK with platform 36. The first command builds the app. The second one tests its real screens with simulated pen and finger input, and it needs neither a phone nor an emulator.

    ./gradlew assembleRelease
    ./gradlew testReleaseUnitTest

### Where to find what

All the code is in `app/src/main/java/com/wavecurve/draw`. The folder `engine` contains everything that paints, calculates and saves (`Scenery.kt` builds the landscapes, `Beach.kt` paints the beach, `Collage.kt` arranges the painted pictures, `Hall.kt` builds the halls and `Look.kt` paints them in 3D), and the folder `ui` contains the canvas and the controls. `MainActivity.kt` and `Panels.kt` connect the two, together with `FilterTool.kt` for the filters and `FaceTool.kt` for the anime head. `StrokeEngine.kt` paints a stroke, `Morph.kt` lets two pens work on the same one, `Puddle.kt` lets watercolor run, `Filters.kt` contains the filters of AquaDraw, `Gmic.kt` calls G'MIC, and `Krita.kt` contains what the pens after Krita need. `Face.kt` shapes the anime head and `Portrait.kt` draws it.

### Building it for Windows

The folder `windows` turns the same source code into a Windows program. `windows/android` holds the parts of Android that AquaDraw uses, written anew on top of Skia, `windows/window/window.c` opens the window and listens to pen, touch, mouse and keys, `unpack.c` lays down the libraries at the first start, and `Frame.kt` connects the two. The app itself knows the difference only in a few places, which ask for `WINDOWS`.

You can build it on Linux with MinGW, xz and a JDK 21, and `JDK_WIN` is the unpacked JDK 21 for Windows, of which the program takes along the small part it needs. The second line tests this layer without Windows.

    JDK_WIN=/path/to/jdk-21-for-windows windows/build.sh
    ./gradlew -p windows test

### Building G'MIC, the brush tips and the heads again

The app builds without these steps, because their results are part of the source code. The first line downloads the source code of G'MIC 4.1.1 and builds the library, its commands and the list of filters. The word `check` also builds a library for your computer, with which the tests try out G'MIC, too. The third line cuts the brush tips out of the resource bundles of Krita, and the last one cuts the heads out of two avatars. Both `pack.py` explain where to find these files.

    NDK=/path/to/android-ndk-r28c tools/gmic/build.sh /tmp/aqua-gmic check
    GMIC_HOST=/tmp/aqua-gmic/libgmic-host.so ./gradlew testReleaseUnitTest --tests '*WorkshopTest*'
    python3 tools/krita/pack.py k4/brushes rgba/brushes app/src/main/assets/tips
    python3 tools/face/pack.py HairSample_Female.vrm HairSample_Male.vrm app/src/main/assets

### Painting the examples again

The scripts in `tools/scenes` painted the examples with the pens of the app. The second line below starts the test that does the painting, and it keeps running until you create a file named `stop` in the `SCENES` folder. The last line separates the layers and packs them into the app.

    export SCENES=/tmp/scenes; mkdir -p $SCENES; pip install numpy pillow scipy
    ./gradlew testReleaseUnitTest --tests '*SceneTest*' --rerun &
    cd tools/scenes
    python3 hall.py --save; python3 city.py --save; python3 girl.py --save
    python3 split.py; python3 pack.py

## Credits

The font is Selawik by Microsoft (SIL Open Font License 1.1) and the icons come from Lucide (ISC License). The app also contains the Kotlin standard library (Apache License 2.0). You can find these licenses in `app/src/main/assets/licenses`.

The Windows version draws with [Skia](https://skia.org) by Google (BSD 3-Clause) through [Skija](https://github.com/HumbleUI/Skija) (Apache License 2.0), reads JSON with [JSON-java](https://github.com/stleary/JSON-java) (public domain) and runs on [Temurin](https://adoptium.net) 21 (GPL 2.0 with Classpath Exception). Their licenses are in `windows/licenses`, and the program lays them down next to the libraries.

Many of the pens and filters follow those of [Krita](https://krita.org). Their code is AquaDraw's own, and 39 brush tips come from the resource bundles of Krita, which David Revoy, Ramon Miranda, Timothée Giet, Wolthera van Hövell and others made free to use under CC0 1.0. [G'MIC](https://github.com/GreycLab/gmic) and CImg by David Tschumperlé and the GREYC laboratory are used under the CeCILL license 2.1, and pocketfft under the BSD 3-Clause license.

The body of the 3D mannequin is based on [MakeHuman](https://github.com/makehumancommunity/makehuman), and the outlined mannequins are traced from [Shisei](https://github.com/wquguru/shisei). The anime heads are part of two sample avatars of [VRoid Studio](https://vroid.com/en/studio) by pixiv. The material used from these three projects is free to use under CC0 1.0. 

Finally, what lies behind the leaves in Lived-In Halls was filled in with [LaMa](https://github.com/advimman/lama) (Apache License 2.0), which is not part of the app itself.
