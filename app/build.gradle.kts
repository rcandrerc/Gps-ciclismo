plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "br.com.gpsciclismo"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.gpsciclismo"
        minSdk = 26
        targetSdk = 35
        // No GitHub Actions o número da execução vira a versão; o app usa isso para saber se há atualização.
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = run
        versionName = "0.1.$run"
        // Firebase (conta e nuvem). Configuração de cliente do projeto gps-ciclismo: não é segredo
        // (vai dentro de todo APK e da página de login); quem protege os dados são as regras do Firestore.
        // Os secrets do Actions FIREBASE_API_KEY / FIREBASE_PROJECT_ID, se existirem, têm prioridade.
        val fbKey = System.getenv("FIREBASE_API_KEY")?.takeIf { it.isNotBlank() } ?: "AIzaSyDSLdFpbFtsQu-BNBnYvRfM7VMWz5SMzBk"
        val fbProject = System.getenv("FIREBASE_PROJECT_ID")?.takeIf { it.isNotBlank() } ?: "gps-ciclismo-92871"
        buildConfigField("String", "FIREBASE_API_KEY", "\"${fbKey.trim()}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${fbProject.trim()}\"")
        // Página de login com Google (GitHub Pages, pasta docs/ do repositório).
        buildConfigField("String", "LOGIN_PAGE_URL", "\"https://rcandrerc.github.io/Gps-ciclismo/login.html\"")
        // Volta da autorização do Strava (docs/strava.html). No app do Strava, o
        // "Authorization Callback Domain" tem que ser rcandrerc.github.io.
        buildConfigField("String", "STRAVA_REDIRECT_URL", "\"https://rcandrerc.github.io/Gps-ciclismo/strava.html\"")
        buildConfigField("String", "UPDATE_BASE_URL", "\"https://github.com/rcandrerc/Gps-ciclismo/releases/download/ultima-versao\"")
    }

    // Chave fixa de desenvolvimento (não é segredo): assim cada APK novo do GitHub
    // instala por cima do anterior sem apagar os treinos salvos.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Assinado com a chave de debug para facilitar instalar o APK direto no celular.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
}
