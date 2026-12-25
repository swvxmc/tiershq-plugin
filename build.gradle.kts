plugins { java }
group = "za.tiernation"
version = "3.26.8"
repositories { maven("https://repo.papermc.io/repository/maven-public/"); mavenCentral() }
dependencies { compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT") }
java { toolchain.languageVersion.set(JavaLanguageVersion.of(21)) }
tasks.withType<JavaCompile> { options.encoding = "UTF-8" }
tasks.named("compileTestJava") { enabled = false }
