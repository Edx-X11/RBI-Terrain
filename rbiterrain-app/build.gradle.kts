// The RBI Terrain window, in one jar with the engine inside: double-click it, or give it a command.
dependencies {
    "implementation"(project(":rbiterrain-core"))
}

tasks.named<Jar>("jar") {
    archiveBaseName.set("rbi-terrain")
    val core = project(":rbiterrain-core").tasks.named<Jar>("jar")
    dependsOn(core)
    from({ zipTree(core.get().archiveFile) }) { exclude("META-INF/MANIFEST.MF") }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes(
            "Main-Class" to "xyz.etworks.rbiterrain.app.App",
            "Implementation-Title" to "RBI Terrain",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "RB Industries (E_DX)"
        )
    }
}
