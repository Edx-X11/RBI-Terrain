// The RBI Terrain engine and its command line: fetch open map data for an area, build the terrain model, export
// it. No runtime dependencies.
plugins {
    `java-library`
}

tasks.jar {
    archiveBaseName.set("rbiterrain-core")
    manifest {
        attributes(
            "Main-Class" to "xyz.etworks.rbiterrain.Cli",
            "Implementation-Title" to "rbiterrain-core",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "RB Industries (E_DX)",
            "Automatic-Module-Name" to "xyz.etworks.rbiterrain"
        )
    }
    from(rootProject.file("LICENSE")) { into("META-INF") }
}
