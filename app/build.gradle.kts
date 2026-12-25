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
    versionCode = 1
    versionName = "1.0.0"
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
