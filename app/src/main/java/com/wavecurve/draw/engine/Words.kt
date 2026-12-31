package com.wavecurve.draw.engine

/** What else people may call a pen when they look for it, besides its name and its kind. */
private val WORDS = mapOf(
    "ballpoint" to "pen biro line", "round" to "line solid", "pencil" to "sketch graphite", "lead" to "sketch graphite", "fineliner" to "pen line thin", "liner" to "ink wet line", "ink" to "pen line comic", "nib" to "pen ink letters fountain", "marker" to "felt pen highlighter",
    "water" to "aquarelle wet wash", "wash" to "aquarelle wet", "veil" to "aquarelle wet wash glaze", "stain" to "watercolor aquarelle wet", "splash" to "watercolor aquarelle wet drops", "flow" to "watercolor aquarelle wet fluid run running liquid", "k_blots" to "aquarelle wet", "k_eroded" to "watercolor aquarelle wet",
    "bristle" to "paint hairs", "oil" to "impasto thick", "canvas" to "paint cloth texture", "crayon" to "wax kids", "airbrush" to "soft spray", "spatter" to "airbrush dots graffiti", "sprinkle" to "dots spray",
    "cloud" to "sky weather", "cumulus" to "cloud sky", "k_smoke" to "cloud fog mist steam", "wisp" to "air breeze sky", "grass" to "plant meadow", "leaves" to "leaf plant tree bush", "crown" to "leaves leaf plant foliage bush", "fruit" to "plant berry grapes", "vine" to "plant ivy leaf leaves", "palm" to "plant leaves tree jungle", "bark" to "tree wood stem",
    "k_grass" to "plant meadow", "k_patch" to "grass plant meadow", "k_herbs" to "plant leaf leaves", "k_bamboo" to "plant leaf jungle", "k_twigs" to "plant leaf leaves bush branches", "k_tufts" to "plant leaf leaves tree", "k_peaks" to "hills landscape rock", "k_snow" to "winter flakes weather",
    "ripple" to "water sea wave lake", "net" to "sea pool caustics", "surf" to "water sea wave foam beach ocean", "bubble" to "water soap", "spark" to "light lights circles", "k_stars" to "glitter stars light", "glow" to "light neon shine", "gloss" to "shiny shine latex plastic", "hair" to "strands fur", "drip" to "drops paint run",
    "crinkle" to "texture grain", "concrete" to "wall stone cement", "crust" to "wall rust old paint", "iron" to "metal rust wall roof", "windows" to "house city building balcony", "k_brick" to "wall house stone", "k_floor" to "ground rock", "k_crag" to "rock stone mountain", "k_scrape" to "stone", "k_crackle" to "cracks old", "k_spines" to "old broken", "k_scales" to "fish dragon snake",
    "scatter" to "dots hearts blossoms flowers birds", "k_splats" to "splash drops blots", "k_hearts" to "love", "k_mecha" to "robot metal machine", "k_blobs" to "round", "k_spikes" to "thorns",
    "k_chalk" to "dry", "k_pastel" to "dry chalk", "k_charcoal" to "coal sketch dry", "k_graphite" to "pencil sketch", "k_creases" to "paper fold", "k_streaks" to "brush", "k_dense" to "brush", "k_glaze" to "brush", "k_scratch" to "brush",
    "k_thick" to "oil", "k_impasto" to "oil", "k_rake" to "oil comb", "k_wet" to "mix oil", "k_wetbristle" to "mix oil brush", "k_blender" to "mix smudge smear",
    "k_tone" to "comic dots halftone raster", "k_hatch" to "comic lines shading", "k_shape" to "area", "k_web" to "lines",
    "smudge" to "smear finger blend", "warp" to "liquify push grow shrink twirl bend", "mirror" to "water mirror lake", "k_clone" to "copy stamp", "k_filter" to "gmic g'mic halftone posterize", "blur" to "soft", "enhance" to "hue saturation brightness color"
)

/** Every word somebody types has to begin a word of the pen's name, of its kind, or of what else it may be called. */
fun Brush.answers(what: String): Boolean {
    fun plain(s: String) = s.lowercase().replace("colour", "color")
    val has = plain("$label ${family.label} ${WORDS[id].orEmpty()}").split(' '); val all = has.joinToString("")
    return plain(what).split(' ', ',').filter { it.isNotEmpty() }.all { w -> has.any { it.startsWith(w) } || w.length > 3 && w in all }
}
