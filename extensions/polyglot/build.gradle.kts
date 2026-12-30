extension {
    name = "extensions/polyglot.mpe"
}

dependencies {
    compileOnly(libs.annotation)
    implementation(libs.gson)
}

android {
    namespace = "icu.nullptr.polyglot.extension"
}
