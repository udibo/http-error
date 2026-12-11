plugins { application }

repositories {
    maven { url = uri(layout.projectDirectory.dir("../build/staging-deploy")) }
    mavenCentral()
}

// The version java/gradle.properties names, which the staged artifact carries.
val httpErrorVersion: String =
    providers.gradleProperty("httpErrorVersion").orNull
        ?: Regex("(?m)^version=(\\S+)").find(file("../gradle.properties").readText())!!.groupValues[1]

dependencies {
    implementation("com.udibo:udibo-http-error:$httpErrorVersion")
}

tasks.withType<JavaCompile>().configureEach { options.release = 21 }

application {
    mainModule = "com.example.consumer"
    mainClass = "com.example.consumer.Main"
}
