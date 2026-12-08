const fs = require('node:fs');
const path = require('node:path');
const {
  withAndroidManifest,
  withDangerousMod,
  withMainApplication
} = require('@expo/config-plugins');

const buildPdfBridgeModuleKotlin = (packageName) => `package ${packageName}

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class PdfBridgeModule(private val reactContext: ReactApplicationContext) :
  ReactContextBaseJavaModule(reactContext) {

  override fun getName(): String = "PdfBridge"

  private fun resolveLocalFile(sourceUri: String): File {
    val cleanPath = if (sourceUri.startsWith("file://")) {
      Uri.parse(sourceUri).path ?: sourceUri.removePrefix("file://")
    } else {
      sourceUri
    }
    val file = File(cleanPath)
    require(file.exists() && file.length() > 0) { "Downloaded PDF file is missing or empty." }
    return file
  }

  private fun getShareableUri(file: File): Uri {
    val authority = "\${reactContext.packageName}.FileSystemFileProvider"
    return FileProvider.getUriForFile(reactContext, authority, file)
  }

  private fun isPackageInstalled(packageName: String): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        reactContext.packageManager.getPackageInfo(
          packageName,
          PackageManager.PackageInfoFlags.of(0)
        )
      } else {
        @Suppress("DEPRECATION")
        reactContext.packageManager.getPackageInfo(packageName, 0)
      }
      true
    } catch (_: Exception) {
      false
    }
  }

  @ReactMethod
  fun saveToDownloads(sourceUri: String, fileName: String, promise: Promise) {
    try {
      val sourceFile = resolveLocalFile(sourceUri)
      val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").let {
        if (it.lowercase().endsWith(".pdf")) it else "$it.pdf"
      }

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
          put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
          put(
            MediaStore.MediaColumns.RELATIVE_PATH,
            "\${Environment.DIRECTORY_DOWNLOADS}/SanitarywareCRM"
          )
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = reactContext.contentResolver
        val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
          ?: throw IllegalStateException("Could not create file in Downloads.")

        resolver.openOutputStream(itemUri)?.use { output ->
          FileInputStream(sourceFile).use { input ->
            input.copyTo(output)
          }
        } ?: throw IllegalStateException("Could not open Downloads output stream.")

        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(itemUri, values, null, null)
        promise.resolve(itemUri.toString())
      } else {
        @Suppress("DEPRECATION")
        val downloadsDir = File(
          Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
          "SanitarywareCRM"
        )
        if (!downloadsDir.exists()) {
          downloadsDir.mkdirs()
        }
        val destFile = File(downloadsDir, safeName)
        FileInputStream(sourceFile).use { input ->
          FileOutputStream(destFile).use { output ->
            input.copyTo(output)
          }
        }
        promise.resolve(Uri.fromFile(destFile).toString())
      }
    } catch (e: Exception) {
      promise.reject("PDF_SAVE_ERROR", e.message ?: "Failed to save PDF to Downloads.", e)
    }
  }

  @ReactMethod
  fun openPdf(sourceUri: String, promise: Promise) {
    try {
      val contentUri = if (sourceUri.startsWith("content://")) {
        Uri.parse(sourceUri)
      } else {
        getShareableUri(resolveLocalFile(sourceUri))
      }

      val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(contentUri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }

      val activity = reactContext.currentActivity
      if (activity != null) {
        activity.startActivity(Intent.createChooser(viewIntent, "Open PDF"))
      } else {
        reactContext.startActivity(viewIntent)
      }
      promise.resolve(true)
    } catch (e: Exception) {
      promise.reject("PDF_OPEN_ERROR", e.message ?: "No PDF viewer app found on this device.", e)
    }
  }

  @ReactMethod
  fun sharePdfOnWhatsApp(
    sourceUri: String,
    phoneDigits: String?,
    caption: String?,
    promise: Promise
  ) {
    try {
      val file = resolveLocalFile(sourceUri)
      val contentUri = getShareableUri(file)

      val baseIntent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, contentUri)
        if (!caption.isNullOrBlank()) {
          putExtra(Intent.EXTRA_TEXT, caption)
        }
        val digits = phoneDigits?.replace(Regex("\\\\D"), "") ?: ""
        if (digits.isNotEmpty()) {
          putExtra("jid", "$digits@s.whatsapp.net")
        }
        clipData = ClipData.newRawUri("Invoice PDF", contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }

      val hasPersonal = isPackageInstalled("com.whatsapp")
      val hasBusiness = isPackageInstalled("com.whatsapp.w4b")

      val targetIntent = if (hasPersonal && !hasBusiness) {
        Intent(baseIntent).apply { setPackage("com.whatsapp") }
      } else if (hasBusiness && !hasPersonal) {
        Intent(baseIntent).apply { setPackage("com.whatsapp.w4b") }
      } else {
        Intent.createChooser(baseIntent, "Share Invoice PDF on WhatsApp").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      }

      val activity = reactContext.currentActivity
      try {
        if (activity != null) {
          activity.startActivity(targetIntent)
        } else {
          reactContext.startActivity(targetIntent)
        }
      } catch (_: Exception) {
        val chooser = Intent.createChooser(baseIntent, "Share Invoice PDF").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (activity != null) {
          activity.startActivity(chooser)
        } else {
          reactContext.startActivity(chooser)
        }
      }
      promise.resolve(true)
    } catch (e: Exception) {
      promise.reject("WHATSAPP_PDF_SHARE_ERROR", e.message ?: "Could not share PDF on WhatsApp.", e)
    }
  }
}
`;

const buildPdfBridgePackageKotlin = (packageName) => `package ${packageName}

import com.facebook.react.ReactPackage
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.uimanager.ViewManager

class PdfBridgePackage : ReactPackage {
  override fun createNativeModules(reactContext: ReactApplicationContext): List<NativeModule> =
    listOf(PdfBridgeModule(reactContext))

  override fun createViewManagers(reactContext: ReactApplicationContext): List<ViewManager<*, *>> =
    emptyList()
}
`;

const ensureQueryPackage = (queries, pkgName) => {
  if (!queries.package) queries.package = [];
  const exists = queries.package.some((item) => item.$?.['android:name'] === pkgName);
  if (!exists) {
    queries.package.push({ $: { 'android:name': pkgName } });
  }
};

const ensureQueryIntent = (queries, actionName, dataAttrs) => {
  if (!queries.intent) queries.intent = [];
  const exists = queries.intent.some((intent) => {
    const actionMatch = (intent.action || []).some((a) => a.$?.['android:name'] === actionName);
    const dataMatch = (intent.data || []).some((d) =>
      Object.entries(dataAttrs).every(([k, v]) => d.$?.[k] === v)
    );
    return actionMatch && dataMatch;
  });
  if (!exists) {
    queries.intent.push({
      action: [{ $: { 'android:name': actionName } }],
      data: [{ $: dataAttrs }]
    });
  }
};

const withPdfBridge = (config) => {
  const packageName = config.android?.package || 'com.sanitarywarecrm';

  let nextConfig = withAndroidManifest(config, (modConfig) => {
    const manifest = modConfig.modResults.manifest;
    if (!manifest.queries) manifest.queries = [{}];
    const queries = manifest.queries[0];

    ensureQueryPackage(queries, 'com.whatsapp');
    ensureQueryPackage(queries, 'com.whatsapp.w4b');
    ensureQueryIntent(queries, 'android.intent.action.VIEW', { 'android:scheme': 'whatsapp' });
    ensureQueryIntent(queries, 'android.intent.action.VIEW', { 'android:mimeType': 'application/pdf' });
    ensureQueryIntent(queries, 'android.intent.action.SEND', { 'android:mimeType': 'application/pdf' });

    return modConfig;
  });

  nextConfig = withMainApplication(nextConfig, (modConfig) => {
    const contents = modConfig.modResults.contents;
    if (!contents.includes('PdfBridgePackage()')) {
      modConfig.modResults.contents = contents.replace(
        /(PackageList\(this\)\.packages\.apply\s*\{[\s\S]*?)(\n\s*\})/,
        '$1\n          add(PdfBridgePackage())$2'
      );
    }
    return modConfig;
  });

  nextConfig = withDangerousMod(nextConfig, [
    'android',
    async (modConfig) => {
      const packagePath = packageName.split('.');
      const targetDir = path.join(
        modConfig.modRequest.platformProjectRoot,
        'app',
        'src',
        'main',
        'java',
        ...packagePath
      );
      fs.mkdirSync(targetDir, { recursive: true });
      fs.writeFileSync(path.join(targetDir, 'PdfBridgeModule.kt'), buildPdfBridgeModuleKotlin(packageName));
      fs.writeFileSync(path.join(targetDir, 'PdfBridgePackage.kt'), buildPdfBridgePackageKotlin(packageName));
      return modConfig;
    }
  ]);

  return nextConfig;
};

module.exports = withPdfBridge;
