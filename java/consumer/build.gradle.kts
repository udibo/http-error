plugins { application }

repositories {
    maven { url = uri(layout.projectDirectory.dir("../build/staging-deploy")) }
    mavenCentral()
}


dependencies {
    implementation("com.udibo:udibo-http-error:" + providers.gradleProperty("httpErrorVersion").getOrElse("0.1.0-SNAPSHOT"))
}

tasks.withType<JavaCompile>().configureEach { options.release = 21 }

application {
    mainModule = "com.example.consumer"
    mainClass = "com.example.consumer.Main"
}
