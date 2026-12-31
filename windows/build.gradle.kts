// AquaDraw for Windows: the same code as the app for Android, on top of a small Android of our own in the folder android.
// See build.sh, which makes the finished program.
plugins { kotlin("jvm") version "2.2.20" }

val app = file("../app/src/main"); val made = layout.buildDirectory.dir("made")
val skija = "0.145.0"

/** The numbers by which the app knows its pictures and fonts. */
val numbers by tasks.registering {
    val from = app.resolve("res"); val to = made.map { it.dir("java/com/wavecurve/draw") }; inputs.dir(from); outputs.dir(to)
    doLast {
        var n = 0x7f010000; val s = StringBuilder("package com.wavecurve.draw;\n\npublic final class R {\n")
        for (kind in listOf("drawable", "font")) { s.append("    public static final class $kind {\n"); from.resolve(kind).listFiles()!!.map { it.nameWithoutExtension }.sorted().forEach { s.append("        public static final int $it = ${n++};\n") }; s.append("    }\n") }
        to.get().asFile.apply { mkdirs() }.resolve("R.java").writeText(s.append("}\n").toString())
    }
}

sourceSets {
    main { java.setSrcDirs(listOf("android", "src", numbers.map { made.get().dir("java") })); kotlin.setSrcDirs(listOf(app.resolve("java"), "android", "src", numbers.map { made.get().dir("java") })); resources.setSrcDirs(listOf<Any>()) }
    test { java.setSrcDirs(listOf<Any>()); kotlin.setSrcDirs(listOf("test")) }
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21 } }
java { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
tasks.withType<JavaCompile> { options.encoding = "UTF-8" }

val native by configurations.creating
dependencies {
    implementation("io.github.humbleui:skija-shared:$skija"); implementation("org.json:json:20261213"); native("io.github.humbleui:skija-windows-x64:$skija") { isTransitive = false }
    testImplementation("junit:junit:4.13.2"); testRuntimeOnly("io.github.humbleui:skija-linux-x64:$skija")
}
tasks.processResources { from(app.resolve("assets")) { into("assets") }; from(app.resolve("res")) { include("drawable/*.xml", "font/*.ttf"); into("res") } }
tasks.test { maxHeapSize = "2g"; testLogging.showStandardStreams = true; environment("ICON", System.getenv("ICON") ?: ""); environment("GMIC_HOST", System.getenv("GMIC_HOST") ?: "") }

/** Everything of the program that is not the exe and Java itself, under the names that window/window.c looks for. */
tasks.register<Sync>("collect") {
    into(layout.buildDirectory.dir("app")); from(tasks.jar) { rename { "aquadraw.jar" } }; from("window/gmic.dll")
    from({ configurations.runtimeClasspath.get().filter { !it.name.startsWith("annotations") } }) { rename { n -> listOf("kotlin-stdlib" to "kotlin", "skija-shared" to "skija", "types" to "types", "json" to "json").first { n.startsWith(it.first) }.second + ".jar" } }
    from({ native.map { zipTree(it) } }) { include("**/skija.dll", "**/icudtl.dat"); eachFile { path = name }; includeEmptyDirs = false }
}
