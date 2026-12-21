plugins { `java-library` }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    compileOnly("com.android.tools.lint:lint-api:31.9.2")
}

tasks.jar {
    manifest.attributes["Lint-Registry-v2"] = "com.foldledger.lint.DesignRegistry"
}
