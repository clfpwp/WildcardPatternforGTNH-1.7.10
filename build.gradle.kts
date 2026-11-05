
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

tasks.test {
    useJUnitPlatform()
    // Isolated probes load real Forge/GT registries. Release each suite's class loaders between workers.
    forkEvery = 1
}

configurations.named("testCompileOnly") {
    extendsFrom(configurations.getByName("compileOnly"))
}

configurations.named("testRuntimeClasspath") {
    // Minecraft's bundled ASM 5 cannot read the Java 17+ GT recipe classes used by these tests.
    exclude(group = "org.ow2.asm", module = "asm-debug-all")
}
