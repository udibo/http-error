// A build that uses udibo-http-error the way an application would: as a published artifact
// from a Maven repository, here the locally staged one (../build/staging-deploy).
// Run from java/: ./gradlew publishAllPublicationsToStagingRepository && ./gradlew -p consumer run
rootProject.name = "udibo-http-error-consumer"
