plugins {
    kotlin("jvm") version "2.0.21"
    application
    id("com.github.johnrengelman.shadow") version "8.3.0"
    // 正确的插件 ID，使用点号而不是冒号
    id("com.guardsquare.proguard.gradle.plugin") version "7.6.0"
}

group = "com.example.novelconverter"
version = "1.0.0"

repositories { mavenCentral() }

kotlin { jvmToolchain(21) }

application {
    mainClass.set("com.example.novelconverter.MainKt")
}

tasks.jar {
    manifest { attributes["Main-Class"] = "com.example.novelconverter.MainKt" }
}

tasks.shadowJar {
    archiveClassifier.set("all")
    mergeServiceFiles()
    manifest { attributes["Main-Class"] = "com.example.novelconverter.MainKt" }
}

tasks.register<proguard.gradle.ProGuardTask>("proguard") {
    dependsOn(tasks.shadowJar)
    val shadowJar = tasks.shadowJar.get()
    injars(shadowJar.archiveFile)
    outjars(layout.buildDirectory.file("proguard/app.jar"))
    configurationFiles.from(file("proguard-rules.pro"))

    val javaHome = System.getProperty("java.home")
    listOf("java.base", "java.desktop", "java.logging", "java.xml", "java.prefs")
        .forEach { mod -> libraryjars("$javaHome/jmods/$mod.jmod") }

    verbose()
    dontshrink()
}

val appName = "NovelEdit"
val inputDir = layout.buildDirectory.dir("jpackage/input").get().asFile
val jpackageOut = layout.buildDirectory.dir("jpackage").get().asFile

tasks.register("prepareJpackage") {
    dependsOn("proguard")
    doLast {
        inputDir.mkdirs()
        copy {
            from(layout.buildDirectory.file("proguard/app.jar"))
            into(inputDir)
        }
        jpackageOut.mkdirs()
    }
}

tasks.register<Exec>("jpackageImage") {
    dependsOn("prepareJpackage")
    val jpackage = File(System.getProperty("java.home"), "bin/jpackage.exe").absolutePath
    commandLine(
        jpackage,
        "--type", "app-image",
        "--name", appName,
        "--app-version", project.version.toString(),
        "--vendor", "NovelEdit",
        "--input", inputDir.absolutePath,
        "--main-jar", "app.jar",
        "--main-class", "com.example.novelconverter.MainKt",
        "--java-options", "-Xmx512m",
        "--dest", jpackageOut.absolutePath,
    )
}

tasks.register<Zip>("packageZip") {
    dependsOn("jpackageImage")
    archiveFileName.set("NovelEdit-${project.version}-portable.zip")
    destinationDirectory.set(layout.buildDirectory.dir("dist"))
    from(layout.buildDirectory.dir("jpackage/$appName")) { into(appName) }
}
