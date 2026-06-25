plugins {
    java
    application
}

group = "space.harbour"
version = "1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Temporal Java SDK
    implementation("io.temporal:temporal-sdk:1.22.0")

    // Logging
    implementation("org.slf4j:slf4j-simple:2.0.9")

    // JSON for signals/payloads
    implementation("com.fasterxml.jackson.core:jackson-databind:2.15.2")
}

// One jar per runnable main — run with: ./gradlew runWorker  etc.
application {
    mainClass = "space.harbour.workflow.worker.OrderWorker"
}

tasks.register<JavaExec>("runWorker") {
    group = "workflow"
    description = "Start the Temporal worker"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "space.harbour.workflow.worker.OrderWorker"
}

tasks.register<JavaExec>("startOrder") {
    group = "workflow"
    description = "Place a new coffee order"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "space.harbour.workflow.starter.StartOrder"
    args = listOf(project.findProperty("orderId")?.toString() ?: "order-001")
}

tasks.register<JavaExec>("sendSignal") {
    group = "workflow"
    description = "Send a signal to a running workflow"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "space.harbour.workflow.starter.SendSignal"
    // Usage: ./gradlew sendSignal -PorderId=order-001 -Psignal=BARISTA_READY
    args = listOf(
        project.findProperty("orderId")?.toString() ?: "order-001",
        project.findProperty("signal")?.toString() ?: "BARISTA_READY"
    )
}
