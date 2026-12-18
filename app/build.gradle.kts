import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuiltArtifactsLoader
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
}

android {
  namespace = "com.example.networktoolkit"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.networktoolkit.tbznkz"
    minSdk = 26
    targetSdk = 36
    versionCode = 28
    versionName = "28.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH")
        ?: (project.findProperty("KEYSTORE_PATH") as? String)
        ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)

      val propsFile = file("${rootDir}/signing.properties")
      val props = Properties()
      if (propsFile.exists()) {
        props.load(propsFile.inputStream())
      }

      storePassword = System.getenv("STORE_PASSWORD")
        ?: (project.findProperty("STORE_PASSWORD") as? String)
        ?: (project.findProperty("storePassword") as? String)
        ?: props.getProperty("STORE_PASSWORD")
        ?: props.getProperty("storePassword")

      keyAlias = System.getenv("KEY_ALIAS")
        ?: (project.findProperty("KEY_ALIAS") as? String)
        ?: (project.findProperty("keyAlias") as? String)
        ?: props.getProperty("KEY_ALIAS")
        ?: props.getProperty("keyAlias")
        ?: "upload"

      keyPassword = System.getenv("KEY_PASSWORD")
        ?: (project.findProperty("KEY_PASSWORD") as? String)
        ?: (project.findProperty("keyPassword") as? String)
        ?: props.getProperty("KEY_PASSWORD")
        ?: props.getProperty("keyPassword")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}



// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

abstract class CopyDatedApkTask : DefaultTask() {
  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val apkFolder: DirectoryProperty

  @get:Internal
  abstract val builtArtifactsLoader: Property<BuiltArtifactsLoader>

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  @get:Input
  @get:Optional
  abstract val dateOverride: Property<String>

  @TaskAction
  fun copyApk() {
    val dateStamp = dateOverride.orNull?.trim()?.takeIf { it.isNotEmpty() }
      ?: LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
    val builtArtifacts = builtArtifactsLoader.get().load(apkFolder.get())
      ?: throw GradleException("Cannot load built APKs from ${apkFolder.get().asFile}")
    val destDir = outputDir.get().asFile
    destDir.mkdirs()
    builtArtifacts.elements.forEach { element ->
      val sourceFile = File(element.outputFile)
      val baseName = sourceFile.name.removeSuffix(".apk")
      val targetApk = File(destDir, "$baseName-$dateStamp.apk")
      val targetBin = File(destDir, "$baseName-$dateStamp.apk.bin")
      sourceFile.copyTo(targetApk, overwrite = true)
      sourceFile.copyTo(targetBin, overwrite = true)
      val digest = MessageDigest.getInstance("SHA-256")
      targetBin.inputStream().use { input ->
        val buffer = ByteArray(8192)
        var read = input.read(buffer)
        while (read >= 0) {
          digest.update(buffer, 0, read)
          read = input.read(buffer)
        }
      }
      val sha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
      logger.lifecycle("Copied dated APK: ${targetApk.path} (${targetApk.length()} bytes)")
      logger.lifecycle("Copied downloadable APK: ${targetBin.path} (${targetBin.length()} bytes, sha256=$sha256)")
    }
  }
}

androidComponents {
  onVariants { variant ->
    val variantName = variant.name
    val capitalizedVariant = variantName.replaceFirstChar { it.uppercaseChar() }
    val copyTask = tasks.register<CopyDatedApkTask>("copy${capitalizedVariant}DatedApk") {
      group = "distribution"
      description = "Copies the $variantName APK to app/$variantName/ with today's date appended to the filename."
      apkFolder.set(variant.artifacts.get(SingleArtifact.APK))
      builtArtifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
      outputDir.set(layout.projectDirectory.dir(variantName))
      dateOverride.set(providers.gradleProperty("apkBuildDate"))
      outputs.upToDateWhen { false }
    }
    tasks.matching { it.name == "assemble$capitalizedVariant" }.configureEach {
      finalizedBy(copyTask)
    }
  }
}
