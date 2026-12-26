package com.nestfinder.voice.actions

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager

class FlashlightController(context: Context) {
    enum class Result { OK, NO_FLASH, UNAVAILABLE }

    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private fun torchCameraId(): String? = try {
        manager.cameraIdList.firstOrNull { id ->
            val c = manager.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    } catch (_: CameraAccessException) { null }

    fun set(on: Boolean): Result {
        val id = torchCameraId() ?: return Result.NO_FLASH
        return try {
            manager.setTorchMode(id, on)
            Result.OK
        } catch (_: CameraAccessException) {
            Result.UNAVAILABLE
        } catch (_: IllegalArgumentException) {
            Result.UNAVAILABLE
        }
    }
}
