plugins {
  alias(libs.plugins.android.application)
}

android {
  namespace = "com.example.boomdownloader"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.example.boomdownloader"
    minSdk = 24
    targetSdk = 36
    versionCode = 2
    versionName = "1.0.1"
    ndk { abiFilters += "arm64-v8a" }
  }

  signingConfigs {
    // v1 (JAR) + v2/v3: works with every installer, including simple file managers.
    getByName("debug") {
      enableV1Signing = true
      enableV2Signing = true
      enableV3Signing = true
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures { viewBinding = true }

  packaging {
    jniLibs {
      // libpython.zip.so, libffmpeg.zip.so, libaria2c.zip.so are zip archives that the
      // library unpacks at runtime; they must be compressed and kept unstripped.
      useLegacyPackaging = true
      keepDebugSymbols += "**/*.zip.so"
    }
    resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.appcompat)
  implementation(libs.google.material)
  implementation(libs.androidx.constraintlayout)
  implementation(libs.androidx.recyclerview)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.kotlinx.coroutines.android)

  // Python + yt-dlp + FFmpeg + aria2c in one AAR
  implementation(libs.ytdlp.boom)
  implementation(libs.ytdlp.boom.commons)
}
