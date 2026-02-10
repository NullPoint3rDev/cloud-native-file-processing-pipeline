import org.gradle.api.tasks.bundling.Jar

plugins {
    id("org.springframework.boot")
}

dependencyManagement {
    imports {
        mavenBom(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)
    }
}

tasks.named<Jar>("jar") { enabled = false }

dependencies {
    implementation(project(":shared"))
    implementation("org.springframework.boot:spring-boot-starter-amqp")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("io.micrometer:micrometer-core")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    implementation("software.amazon.awssdk:s3:2.21.42")
    implementation("net.coobird:thumbnailator:0.4.20")
    implementation("org.apache.pdfbox:pdfbox:3.0.1")
    implementation("org.apache.tika:tika-core:2.9.2")
    implementation("org.apache.tika:tika-parsers-standard-package:2.9.2")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.amqp:spring-rabbit-test")
}
