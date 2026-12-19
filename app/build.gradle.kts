plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.bateriadoctor"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bateriadoctor"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Keystore fixa dentro do repositório: assim todo APK gerado pelo GitHub tem a MESMA
    // assinatura e você consegue atualizar o app por cima sem desinstalar.
    // Para usar a sua própria, defina as variáveis de ambiente KEYSTORE_FILE, KEYSTORE_PASSWORD,
    // KEY_ALIAS e KEY_PASSWORD (o workflow já faz isso se existirem Secrets no repositório).
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "bateriadoctor.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "bateriadoctor"
            keyAlias = System.getenv("KEY_ALIAS") ?: "bateriadoctor"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "bateriadoctor"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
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
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    // O lint não deve impedir a geração do APK por avisos de estilo.
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
