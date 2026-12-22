package org.stypox.dicio.cards

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.net.Uri
import androidx.core.content.getSystemService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Executes a resolved [ActionRequest] via standard Android intents / camera torch. */
@Singleton
class ActionExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun execute(action: ActionRequest): String {
        return try {
            when (action) {
                is ActionRequest.Dial -> launch(
                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.number}")),
                    "Appel préparé : ${action.number}",
                )
                is ActionRequest.Sms -> launch(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("sms:${action.recipient}")),
                    "Message prêt pour ${action.recipient}",
                )
                is ActionRequest.Mail -> launch(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${action.recipient}")),
                    "Mail prêt pour ${action.recipient}",
                )
                is ActionRequest.Navigate -> {
                    val uri = Uri.parse("geo:0,0?q=${Uri.encode(action.address)}")
                    val intent = Intent(Intent.ACTION_VIEW, uri)
                    intent.setPackage("app.organicmaps")
                    try {
                        launch(intent, "Itinéraire : ${action.address}")
                    } catch (_: android.content.ActivityNotFoundException) {
                        intent.setPackage(null)
                        launch(intent, "Itinéraire : ${action.address}")
                    }
                }
                is ActionRequest.OpenUrl -> launch(
                    Intent(Intent.ACTION_VIEW, Uri.parse(action.url)),
                    "Ouverture de ${action.url}",
                )
                is ActionRequest.LaunchApp -> {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(action.packageName)
                    if (launchIntent == null) {
                        "Application introuvable : ${action.packageName}"
                    } else {
                        launch(launchIntent, "Ouverture de ${action.packageName}")
                    }
                }
                is ActionRequest.DeviceAction -> when (action.action) {
                    PersonalAction.FLASHLIGHT -> toggleTorch()
                    PersonalAction.QR_SCANNER -> openQrScanner()
                }
            }
        } catch (e: Exception) {
            "Action impossible : ${e.message ?: e::class.simpleName}"
        }
    }

    private fun launch(intent: Intent, success: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return success
    }

    private fun toggleTorch(): String {
        val cameraManager = context.getSystemService<CameraManager>()
            ?: return "Caméra indisponible"
        val cameraId = cameraManager.cameraIdList.firstOrNull()
            ?: return "Caméra introuvable"
        return try {
            cameraManager.setTorchMode(cameraId, true)
            "Lampe de poche allumée"
        } catch (e: Exception) {
            "Lampe impossible : ${e.message ?: e::class.simpleName}"
        }
    }

    private fun openQrScanner(): String {
        val scanIntent = Intent("com.google.zxing.client.android.SCAN")
        val resolved = scanIntent.resolveActivity(context.packageManager)
        if (resolved != null) {
            return launch(scanIntent, "Ouverture du scanner QR")
        }
        val chooser = Intent.createChooser(
            Intent(Intent.ACTION_VIEW, Uri.parse("android-app://com.google.zxing.client.android")),
            "Choisir une appli de scan QR",
        )
        return launch(chooser, "Aucun scanner QR disponible : choisissez une appli")
    }
}
