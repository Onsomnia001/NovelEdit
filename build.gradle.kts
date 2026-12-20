plugins {
    kotlin("jvm") version "2.0.21"
    application
    id("com.gradleup.shadow") version "8.3.0"
}

group = "com.example.novelconverter"
version = "1.0.0"

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("com.example.novelconverter.MainKt")
}

tasks.jar {
    manifest {
        attributes["Main-Class"] = "com.example.novelconverter.MainKt"
    }
}

// 1. 合并依赖为单个可执行 jar
tasks.shadowJar {
    archiveClassifier.set("all")
    mergeServiceFiles()
    manifest {
        attributes["Main-Class"] = "com.example.novelconverter.MainKt"
    }
}

// 2. 准备 jpackage 输入目录
val appName = "NovelEdit"
val inputDir = layout.buildDirectory.dir("jpackage/input").get().asFile
val jpackageOut = layout.buildDirectory.dir("jpackage").get().asFile

tasks.register("prepareJpackage") {
    dependsOn(tasks.shadowJar)
    doLast {
        inputDir.mkdirs()
        copy {
            from(tasks.shadowJar.get().archiveFile)
            into(inputDir)
            rename { "app.jar" }
        }
        jpackageOut.mkdirs()
    }
}

// 3. jpackage 生成便携目录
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

// 4. 打成最终 zip
tasks.register<Zip>("packageZip") {
    dependsOn("jpackageImage")
    archiveFileName.set("NovelEdit-${project.version}-portable.zip")
    destinationDirectory.set(layout.buildDirectory.dir("dist"))
    from(layout.buildDirectory.dir("jpackage/$appName")) {
        into(appName)
    }
}
