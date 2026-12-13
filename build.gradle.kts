plugins { java }
group = "cn.nosimc"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}
dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.1-R0.1-SNAPSHOT")
    testImplementation("junit:junit:4.13.2")
}
java { toolchain { languageVersion.set(JavaLanguageVersion.of(25)) } }
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}
tasks.processResources {
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") { expand("version" to project.version) }
}
tasks.jar { archiveFileName.set("Peifang-${project.version}.jar") }

// A separate server test JAR; these test helpers never enter the delivered plugin.
val smokeTest by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
}
tasks.register<Jar>("smokeJar") {
    dependsOn(tasks.named(smokeTest.classesTaskName))
    archiveFileName.set("Peifang-smoke.jar")
    from(sourceSets.main.get().output) { exclude("plugin.yml") }
    from(smokeTest.output)
}
