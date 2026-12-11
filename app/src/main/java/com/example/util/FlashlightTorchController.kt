package com.example.util

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager

/**
 * Controls the rear camera flash LED in torch mode for illuminating dark drum labels
 * and warehouse racks. Uses [CameraManager.setTorchMode] (API 23+), which does not
 * require runtime CAMERA permission and gracefully reports unavailability on flashless devices.
 */
object FlashlightTorchController {

    fun hasFlash(context: Context): Boolean = findFlashCameraId(context) != null

    fun setTorchEnabled(context: Context, enabled: Boolean): Boolean {
        val cameraId = findFlashCameraId(context) ?: return false
        return try {
            val manager = context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return false
            manager.setTorchMode(cameraId, enabled)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findFlashCameraId(context: Context): String? {
        val appContext = context.applicationContext
        val pm = appContext.packageManager ?: return null
        if (!pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) return null
        val manager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return try {
            val ids = manager.cameraIdList
            var fallbackFlashId: String? = null
            for (id in ids) {
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return id
                }
                if (fallbackFlashId == null) {
                    fallbackFlashId = id
                }
            }
            fallbackFlashId
        } catch (_: Exception) {
            null
        }
    }
}
