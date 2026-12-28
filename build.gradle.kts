import java.nio.file.Files
import java.util.UUID
import groovy.json.JsonSlurper
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

plugins {
    idea
    `maven-publish`
    jacoco
    id("net.minecraftforge.gradle") version "6.0.54"
    id("org.parchmentmc.librarian.forgegradle") version "1.2.0"
    id("org.spongepowered.mixin") version "0.7.38"
}

group = "com.goodcontent"
version = property("mod_version") as String
base {
    archivesName.set(property("artifact_name") as String)
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
}

// Mirror the pack's exact optional-upstream repairs only in the nonshipping source fixture.
val nativeFixture by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}
val authoredRespiteOverrides = listOf(
    "recipes/filling/water_cup.json", "recipes/pouring/water_cup.json",
    "recipes/emptying/water_cup.json", "loot_tables/blocks/kettle.json",
    "advancements/main/stunt_tea_bush.json"
).associateWith { file("../../good-content-modpack/kubejs/data/farmersrespite/$it") }
val validateNativeOverrides by tasks.registering {
    inputs.files(authoredRespiteOverrides.values)
    doLast {
        authoredRespiteOverrides.forEach { (relative, authored) ->
            check(authored.isFile && authored.canRead()) { "Missing authored native fixture override $relative: $authored" }
        }
    }
}
tasks.named<ProcessResources>(nativeFixture.processResourcesTaskName) {
    dependsOn(validateNativeOverrides)
    authoredRespiteOverrides.forEach { (relative, authored) ->
        from(authored) { into("data/farmersrespite/${relative.substringBeforeLast('/')}") }
    }
}

val nativeRunDirectory = file("run-gametest/attempts/${UUID.randomUUID()}")

minecraft {
    mappings("official", property("minecraft_version") as String)
    copyIdeResources = true
    jarJar.enable()

    runs {
        configureEach {
            workingDirectory(project.file("run"))
            property("forge.logging.console.level", "debug")
            property("mixin.env.remapRefMap", "true")
            property("mixin.env.refMapRemappingFile", "${projectDir}/build/createSrgToMcp/output.srg")
            mods {
                create(property("mod_id") as String) {
                    source(sourceSets.main.get())
                }
            }
        }
        create("client")
        create("server") { arg("--nogui") }
        create("gameTestServer") {
            workingDirectory(nativeRunDirectory)
            property("forge.enableGameTest", "true")
            property("forge.gameTestServer", "true")
            property("forge.enabledGameTestNamespaces", property("mod_id") as String)
            mods { named(property("mod_id") as String) { source(nativeFixture) } }
            arg("--nogui")
        }
    }
}

// Only the exact reviewed KC 1.7.0 archive can supply native drink bytecode.
val kcPath = providers.gradleProperty("kaleidoscopeJar").orNull
    ?: throw GradleException("Bind pinned KC 1.7.0 via -PkaleidoscopeJar=/absolute/path")
val kcHash = "18748b04e951ba42b6850716c16e315d4cc8b33a6f7b76e3d9f1c27b74fdd8c9"
val kcCache = file(".gradle/kc-provider")
val kcDirectory = kcCache.resolve(kcHash)
val admittedKc = providers.exec {
    commandLine("python3", "-B", file("gradle/immutable-provider.py"), file(kcPath), kcCache,
        "kaleidoscope-cookery", "--sha256", kcHash)
}.standardOutput.asText.get().trim()
check(admittedKc == kcHash) { "Pinned KC snapshot did not return the reviewed identity" }

repositories {
    exclusiveContent {
        forRepository { flatDir { dirs(kcDirectory) } }
        filter { includeVersion("goodcontent.kc.local", "kaleidoscope-cookery", kcHash) }
    }
    maven("https://maven.minecraftforge.net")
    maven("https://maven.createmod.net")
    maven("https://maven.ithundxr.dev/mirror")
    maven("https://maven.tterrag.com/")
    maven("https://harleyoconnor.com/maven")
    maven("https://repo.spongepowered.org/repository/maven-public/")
    maven("https://maven.llamalad7.mixinextras.org/releases/")
    maven("https://maven.valkyrienskies.org") { content { includeGroup("org.valkyrienskies.core") } }
    maven("https://www.cursemaven.com") { content { includeGroup("curse.maven") } }
    mavenCentral()
}

dependencies {
    minecraft("net.minecraftforge:forge:${property("minecraft_version")}-${property("forge_version")}")
    compileOnly(fg.deobf("goodcontent.kc.local:kaleidoscope-cookery:$kcHash"))
    val physiologyClasses = providers.gradleProperty("physiologyCompileClasses").orNull
        ?: "../diet-nutrition-and-metabolism/build/classes/java/main"
    check(file(physiologyClasses).resolve("com/goodcontent/nutritionandmetabolism/api/BeverageProfiles.class").isFile) {
        "Compile Physiology first or bind -PphysiologyCompileClasses=/absolute/classes/path"
    }
    compileOnly(files(physiologyClasses))
    testRuntimeOnly(files(physiologyClasses)) // pure paid-batch conversion tests only
    compileOnly(fg.deobf("curse.maven:diet-443570:4813904"))
    testRuntimeOnly(fg.deobf("curse.maven:diet-443570:4813904"))
    // Existing Spice native-placed completion event; source-only compiled classes, never a packaged JAR.
    val placedSpiceClasses = providers.gradleProperty("typedSpiceCompileClasses").orNull
        ?: throw GradleException("Bind compiled Spice API via -PtypedSpiceCompileClasses=/absolute/classes/path")
    check(file(placedSpiceClasses).resolve("com/goodcontent/spicesandseasoning/api/event/NativePlacedServingEvent.class").isFile) {
        "Missing compiled native placed-serving event: $placedSpiceClasses"
    }
    compileOnly(files(placedSpiceClasses))
    implementation(fg.deobf("com.simibubi.create:create-${property("minecraft_version")}:6.0.8-291:slim"))
    implementation(fg.deobf("net.createmod.ponder:Ponder-Forge-${property("minecraft_version")}:1.0.92"))
    compileOnly(fg.deobf("dev.engine-room.flywheel:flywheel-forge-api-${property("minecraft_version")}:1.0.5"))
    runtimeOnly(fg.deobf("dev.engine-room.flywheel:flywheel-forge-${property("minecraft_version")}:1.0.5"))
    implementation(fg.deobf("com.tterrag.registrate:Registrate:MC1.20-1.3.3"))
    compileOnly(annotationProcessor("io.github.llamalad7:mixinextras-common:0.5.0")!!)
    implementation(jarJar("io.github.llamalad7:mixinextras-forge:[0.5.0,0.6.0)")!!)
    annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
    compileOnly(fg.deobf("curse.maven:ars-nouveau-401955:6688854"))
    compileOnly(fg.deobf("curse.maven:hyle-609850:7736352"))
    compileOnly(fg.deobf("curse.maven:thirst-was-taken-679270:6660408"))
    compileOnly(fg.deobf("curse.maven:cold-sweat-506194:9391559"))
    compileOnly(fg.deobf("curse.maven:pollution-of-the-realms-269973:9919400"))
    compileOnly(fg.deobf("curse.maven:little-logistics-570050:4799459"))
    compileOnly(fg.deobf("curse.maven:weather-storms-tornadoes-237746:5244118"))
    compileOnly(fg.deobf("curse.maven:creativecore-257814:7649757"))
    compileOnly(fg.deobf("curse.maven:ambientsounds-254284:7550220"))
    compileOnly(fg.deobf("curse.maven:oculus-581495:6020952"))
    compileOnly(fg.deobf("curse.maven:sophisticated-core-618298:10158083"))
    compileOnly(fg.deobf("curse.maven:sophisticated-storage-619320:10219308"))
    compileOnly(fg.deobf("curse.maven:sophisticated-backpacks-422301:10219307"))
    compileOnly(fg.deobf("curse.maven:curios-api-309927:6418456"))
    compileOnly(fg.deobf("curse.maven:mantle-74924:9446748"))
    compileOnly(fg.deobf("curse.maven:tinkers-construct-74072:8944121"))
    runtimeOnly(fg.deobf("curse.maven:tinkers-construct-74072:8944121"))
    runtimeOnly(fg.deobf("curse.maven:mantle-74924:9446748"))
    compileOnly(fg.deobf("curse.maven:polymorph-388800:6450982"))
    compileOnly(fg.deobf("curse.maven:architectury-api-419699:5137938"))
    compileOnly(fg.deobf("curse.maven:epic-fight-mod-405076:8049910"))
    compileOnly(fg.deobf("curse.maven:valkyrien-skies-258371:7906689"))
    compileOnly(fg.deobf("curse.maven:realistic-block-physics-375616:6393411"))
    compileOnly(fg.deobf("curse.maven:realistic-physics-1030082:6026115"))
    compileOnly(fg.deobf("curse.maven:rehooked-1096531:6341096"))
    testRuntimeOnly(fg.deobf("curse.maven:rehooked-1096531:6341096"))
    compileOnly(fg.deobf("curse.maven:patchouli-306770:7731017"))
    compileOnly("org.valkyrienskies.core:api:1.1.0+cf208d8b56")
    runtimeOnly(fg.deobf("curse.maven:thirst-was-taken-679270:6660408"))
    runtimeOnly(fg.deobf("curse.maven:curios-api-309927:6418456"))
    runtimeOnly(fg.deobf("curse.maven:architectury-api-419699:5137938"))
    runtimeOnly(fg.deobf("curse.maven:farmers-delight-398521:8765179"))
    runtimeOnly(fg.deobf("curse.maven:farmers-respite-551453:5543547"))
    compileOnly(fg.deobf("curse.maven:brewin-and-chewin-637808:6237884"))
    runtimeOnly(fg.deobf("curse.maven:brewin-and-chewin-637808:6237884"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation("com.google.code.gson:gson:2.10.1")
}

val compiledWaterRefmap = layout.buildDirectory.file("tmp/compileJava/compileJava-refmap.json")
tasks.named<Jar>("jar") {
    destinationDirectory.set(layout.buildDirectory.dir("intermediate-jars"))
    dependsOn(tasks.named("compileJava"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(compiledWaterRefmap) { rename { "water_collection.refmap.json" } }
    finalizedBy("reobfJar")
}

tasks.named<JavaCompile>("compileJava") {
    outputs.files(compiledWaterRefmap, layout.buildDirectory.file("tmp/compileJava/compileJava-mappings.tsrg"))
    // A missing processor output requires recompiling the mixins, not an empty incremental pass.
    options.isIncremental = false
    doLast { check(compiledWaterRefmap.get().asFile.isFile) { "Production Mixin refmap was not generated" } }
}

tasks.named<Jar>("jarJar") {
    destinationDirectory.set(layout.buildDirectory.dir("intermediate-jars"))
    archiveClassifier.set("bundled-dev")
    dependsOn(tasks.named("compileJava"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(compiledWaterRefmap) { rename { "water_collection.refmap.json" } }
    finalizedBy("reobfJarJar")
}
val runtimeArchive = layout.buildDirectory.file("reobfJarJar/output.jar")
val verifyBundledWaterRuntime by tasks.registering {
    group = "verification"
    dependsOn(tasks.named("reobfJarJar"))
    inputs.files(runtimeArchive, compiledWaterRefmap)
    doLast {
        ZipFile(runtimeArchive.get().asFile).use { zip ->
            val refmap = zip.getEntry("water_collection.refmap.json") ?: error("Missing runtime Water refmap")
            check(zip.entries().asSequence().count { it.name == refmap.name } == 1)
            val archivedRefmap = zip.getInputStream(refmap).use { it.readBytes() }
            check(archivedRefmap.contentEquals(compiledWaterRefmap.get().asFile.readBytes())) {
                "Runtime Water refmap differs from the compile processor output"
            }
            val mapping = JsonSlurper().parse(archivedRefmap) as Map<*, *>
            check((mapping["mappings"] as? Map<*, *>)?.isNotEmpty() == true) { "Empty or invalid runtime Water refmap" }
            val metadata = zip.getEntry("META-INF/jarjar/metadata.json") ?: error("Missing JarJar metadata")
            val bundled = zip.getInputStream(metadata).reader().use { JsonSlurper().parse(it) } as Map<*, *>
            val entries = bundled["jars"] as? List<*> ?: error("Missing nested providers")
            val extra = entries.filterIsInstance<Map<*, *>>().singleOrNull {
                val id = it["identifier"] as? Map<*, *>
                id?.get("group") == "io.github.llamalad7" && id["artifact"] == "mixinextras-forge"
            } ?: error("Expected exactly one MixinExtras Forge in the Water runtime archive")
            val path = extra["path"] as? String ?: error("Missing MixinExtras archive path")
            check(path.startsWith("META-INF/jarjar/") && zip.entries().asSequence().count { it.name == path } == 1)
            val nested = zip.getEntry(path)
            ZipInputStream(zip.getInputStream(nested)).use { contained ->
                val names = generateSequence { contained.nextEntry }.map { it.name }.toSet()
                check("com/llamalad7/mixinextras/platform/forge/MixinExtrasConfigPlugin.class" in names &&
                    names.any { it.startsWith("META-INF/jars/MixinExtras-") && it.endsWith(".jar") }) {
                    "Water runtime contains no functional nested MixinExtras Forge provider"
                }
            }
        }
    }
}
val stageRuntimeJar by tasks.registering {
    group = "build"
    description = "Stages the verified reobfuscated bundle under the canonical release filename."
    dependsOn(verifyBundledWaterRuntime)
    inputs.file(runtimeArchive)
    val destination = layout.buildDirectory.file("libs/${base.archivesName.get()}-$version.jar")
    outputs.file(destination)
    doLast {
        val target = destination.get().asFile.toPath()
        Files.createDirectories(target.parent)
        val temporary = Files.createTempFile(target.parent, ".water-runtime-", ".part")
        try {
            Files.copy(runtimeArchive.get().asFile.toPath(), temporary, StandardCopyOption.REPLACE_EXISTING)
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temporary) }
    }
}

tasks.named("assemble") {
    dependsOn(stageRuntimeJar)
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

tasks.test {
    useJUnitPlatform()
    val main = sourceSets.main.get()
    inputs.files(main.allSource.sourceDirectories, main.output.classesDirs)
    doFirst {
        systemProperty("water.main.classes", main.output.classesDirs.asPath)
        systemProperty("water.main.sources", main.allJava.sourceDirectories.asPath)
    }
    finalizedBy(tasks.jacocoTestReport)
}

val verifyServingEffectsWithoutProvider by tasks.registering(JavaExec::class) {
    group = "verification"
    classpath = sourceSets.test.get().runtimeClasspath
    dependsOn(tasks.testClasses)
    mainClass.set("com.goodcontent.watercollection.api.ServingEffectsAbsentControls")
}
tasks.named("check") { dependsOn(verifyServingEffectsWithoutProvider) }

tasks.register("headlessGameTest") {
    group = "verification"
    description = "Runs Forge game tests in a headless dedicated server."
    dependsOn("runGameTestServer")
}

tasks.register("verifyFast") {
    group = "verification"
    description = "Runs deterministic unit/resource checks without Forge game tests."
    dependsOn(tasks.named("check"), "verifyNativeSetup")
}
val verifyNativeSetup by tasks.registering(Exec::class) {
    commandLine("python3", "-B", "-m", "unittest", "discover", "-s", "scripts", "-p", "test_native_*.py")
}

val verifyNativeDiagnostics by tasks.registering {
    group = "verification"
    dependsOn(tasks.named("headlessGameTest"))
    doLast {
        exec {
            commandLine("python3", "-B", "scripts/audit_native_diagnostics.py", "52",
                nativeRunDirectory.resolve("logs/latest.log").absolutePath,
                nativeRunDirectory.resolve("logs/debug.log").absolutePath)
        }
    }
}
tasks.register("verifyFull") {
    group = "verification"
    description = "Runs unit checks, native GameTests and strict native diagnostics."
    dependsOn(tasks.named("verifyFast"))
    dependsOn(verifyNativeDiagnostics)
}

val prepareNativeAttempt = tasks.register("prepareNativeAttempt") {
    notCompatibleWithConfigurationCache("Each native attempt needs a fresh configuration-scoped directory")
    doLast {
        check(!Files.isSymbolicLink(nativeRunDirectory.parentFile.toPath()) &&
            !Files.isSymbolicLink(nativeRunDirectory.parentFile.parentFile.toPath())) { "Native attempt ancestry must not be a symlink" }
        check(!nativeRunDirectory.exists()) { "Refusing an existing native attempt: $nativeRunDirectory" }
        check(nativeRunDirectory.mkdirs()) { "Cannot create native attempt: $nativeRunDirectory" }
        logger.lifecycle("Native GameTest fresh attempt admitted: $nativeRunDirectory")
    }
}

val syncGameTestStructures = tasks.register<Sync>("syncGameTestStructures") {
    dependsOn(prepareNativeAttempt)
    from(layout.projectDirectory.dir("src/main/resources/gameteststructures"))
    into(nativeRunDirectory.resolve("gameteststructures"))
}

tasks.matching { it.name.startsWith("prepareRunGameTestServer") }.configureEach {
    dependsOn(syncGameTestStructures, tasks.named(nativeFixture.classesTaskName))
    doLast {
        exec { commandLine("python3", "-B", "scripts/ensure_native_properties.py", nativeRunDirectory.absolutePath) }
    }
}
tasks.matching { it.name == "runGameTestServer" }.configureEach {
    doFirst {
        val actual = file(minecraft.runs.getByName("gameTestServer").workingDirectory)
        check(actual.canonicalFile == nativeRunDirectory.canonicalFile) { "Native working-directory drift: $actual" }
        check(!nativeRunDirectory.resolve("world").exists()) { "Refusing existing native world: $nativeRunDirectory" }
    }
}

tasks.processResources {
    val props = mapOf(
        "minecraft_version" to project.property("minecraft_version"),
        "forge_version" to project.property("forge_version"),
        "mod_id" to project.property("mod_id"),
        "mod_name" to project.property("mod_name"),
        "mod_version" to project.property("mod_version")
    )
    inputs.properties(props)
    filesMatching(listOf("META-INF/mods.toml", "pack.mcmeta")) {
        expand(props)
    }
}

mixin {
    add(sourceSets.main.get(), "water_collection.refmap.json")
    config("water_collection.mixins.json")
}

// The applied script does not have the build plugin types on its compile classpath.
extra["nativeFixtureRemapTaskType"] = net.minecraftforge.gradle.userdev.tasks.RenameJarSrg2Mcp::class.java
extra["nativeFixtureNamedMappings"] = layout.file(providers.provider {
    val coordinate = net.minecraftforge.gradle.mcp.MCPRepo.getMappingDep(minecraft.mappingChannel.get(), minecraft.mappingVersion.get())
    net.minecraftforge.gradle.common.util.MavenArtifactDownloader.generate(project, coordinate, false)
        ?: error("Missing fixture mappings: $coordinate")
})
// Fixture-only classpath is resolved lazily, so ordinary compile/test and standalone staging don't need Compat/HUD.
apply(from = "gradle/native-compat-providers.gradle")
