plugins { java }
group = "za.tiernation"
version = "2.0.0"
repositories { maven("https://repo.papermc.io/repository/maven-public/"); mavenCentral() }
dependencies { compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT"); compileOnly("io.netty:netty-transport:4.1.118.Final") }
java { toolchain.languageVersion.set(JavaLanguageVersion.of(21)) }
tasks.withType<JavaCompile> { options.encoding = "UTF-8" }
tasks.named("compileTestJava") { enabled = false }
