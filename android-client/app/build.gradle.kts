import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Properties

fun normalizeBaseUrl(raw: String, defaultPort: Int? = null): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val hasScheme = trimmed.startsWith("http://") || trimmed.startsWith("https://")
    val withScheme = when {
        hasScheme -> trimmed
        defaultPort != null -> "http://$trimmed"
        else -> "https://$trimmed"
    }
    val withoutTrail = withScheme.trimEnd('/')
    val afterScheme = withoutTrail.substringAfter("://")
    val hostPort = afterScheme.substringBefore("/")
    val finalHostPort = if (defaultPort != null && !hostPort.contains(":")) {
        "$hostPort:$defaultPort"
    } else {
        hostPort
    }
    val prefix = withoutTrail.substringBefore("://") + "://"
    return "$prefix$finalHostPort/"
}

fun detectPublicApiUrl(rootDir: File, propertyOverride: String?): String {
    val override = propertyOverride?.trim()
    if (!override.isNullOrEmpty()) {
        return normalizeBaseUrl(override, defaultPort = null)
    }
    val localPropsFile = File(rootDir, "local.properties")
    if (localPropsFile.exists()) {
        val props = Properties()
        localPropsFile.inputStream().use { props.load(it) }
        val configured = props.getProperty("public.api.url")?.trim()
        if (!configured.isNullOrEmpty()) {
            return normalizeBaseUrl(configured, defaultPort = null)
        }
    }
    return ""
}

fun detectHostLanIp(rootDir: File): String {
    val localPropsFile = File(rootDir, "local.properties")
    if (localPropsFile.exists()) {
        val props = Properties()
        localPropsFile.inputStream().use { props.load(it) }
        val overrideHost = props.getProperty("api.host")?.trim()
        if (!overrideHost.isNullOrEmpty()) return overrideHost
    }
    val virtualPattern = Regex("(?i).*(virtual|vmware|vbox|wsl|hyper-v|docker|vethernet|loopback|teredo|bluetooth).*")
    val candidates = mutableListOf<String>()
    runCatching {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
            val desc = "${iface.name} ${iface.displayName}"
            if (virtualPattern.matches(desc)) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    candidates += addr.hostAddress ?: continue
                }
            }
        }
    }
    return candidates.firstOrNull { it.startsWith("192.168.") }
        ?: candidates.firstOrNull()
        ?: "10.0.2.2"
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.dnc.ailang"
    compileSdk = 36

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            keystorePropsFile.inputStream().use { load(it) }
        }
    }
    val hasReleaseSigning = keystorePropsFile.exists() &&
        !keystoreProps.getProperty("storeFile").isNullOrBlank() &&
        rootProject.file(keystoreProps.getProperty("storeFile")).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "com.dnc.ailang"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val detectedLanIp = detectHostLanIp(rootProject.projectDir)
        val lanApiUrl = normalizeBaseUrl(detectedLanIp, defaultPort = 8000)
        val publicApiUrl = detectPublicApiUrl(
            rootProject.projectDir,
            project.findProperty("publicApiUrl")?.toString(),
        )
        buildConfigField("String", "API_BASE_URL", "\"http://10.0.2.2:8000/\"")
        buildConfigField("String", "WS_BASE_URL", "\"ws://10.0.2.2:8000/\"")
        buildConfigField("String", "LAN_API_BASE_URL", "\"$lanApiUrl\"")
        buildConfigField("String", "PUBLIC_API_BASE_URL", "\"$publicApiUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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
    implementation(libs.androidx.core.ktx)
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    // Room (Offline-First SQLite)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // WorkManager (Background Bidirectional Sync)
    implementation(libs.androidx.work.runtime.ktx)

    // Retrofit2 + OkHttp (REST + Real-time WebSocket)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Firebase Cloud Messaging
    implementation(libs.firebase.messaging.ktx)

    testImplementation(libs.junit)
}
