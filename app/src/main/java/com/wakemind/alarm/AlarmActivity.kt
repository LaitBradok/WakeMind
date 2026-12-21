package com.wakemind.alarm

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.wakemind.alarm.alarm.AlarmService
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.databinding.ActivityAlarmBinding
import com.wakemind.alarm.face.EyeOpenAnalyzer
import com.wakemind.alarm.face.MathChallengeDialog
import com.wakemind.alarm.sleep.SleepTracker
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class AlarmActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAlarmBinding
    private lateinit var prefs: AppPreferences
    private lateinit var analyzer: EyeOpenAnalyzer
    private lateinit var cameraExecutor: ExecutorService

    private var cameraProvider: ProcessCameraProvider? = null
    private var finished = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            showCameraError()
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityAlarmBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        prefs = AppPreferences(this)

        if (!prefs.alarmRinging) {
            finish()
            return
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Назад заблокирована: отключить можно только проверкой
                }
            }
        )

        cameraExecutor = Executors.newSingleThreadExecutor()

        analyzer = EyeOpenAnalyzer(object : EyeOpenAnalyzer.Listener {

            override fun onFaceState(
                state: EyeOpenAnalyzer.State,
                heldMillis: Long
            ) {
                updateFaceUi(state, heldMillis)
            }

            override fun onVerified() {
                completeByFace()
            }
        })

        binding.btnEmergency.setOnClickListener {
            MathChallengeDialog.show(this) {
                completeByEmergency()
            }
        }

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun updateFaceUi(
        state: EyeOpenAnalyzer.State,
        heldMillis: Long
    ) {
        if (finished) return

        when (state) {
            EyeOpenAnalyzer.State.NO_FACE -> {
                binding.tvFaceStatus.setText(R.string.face_search)
                binding.eyeProgress.progress = 0
            }

            EyeOpenAnalyzer.State.EYES_CLOSED -> {
                binding.tvFaceStatus.setText(R.string.face_open_eyes)
                binding.eyeProgress.progress = 0
            }

            EyeOpenAnalyzer.State.EYES_OPEN -> {
                binding.tvFaceStatus.setText(R.string.face_hold)
                binding.eyeProgress.progress = heldMillis.toInt()
            }
        }
    }

    private fun startCamera() {

        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider

                val selector = CameraSelector.DEFAULT_FRONT_CAMERA

                if (provider.hasCamera(selector)) {

                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(binding.previewView.surfaceProvider)
                    }

                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(
                            ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                        )
                        .build()
                        .also {
                            it.setAnalyzer(cameraExecutor, analyzer)
                        }

                    provider.unbindAll()
                    provider.bindToLifecycle(
                        this,
                        selector,
                        preview,
                        analysis
                    )

                    binding.tvFaceStatus.setText(R.string.face_search)

                } else {
                    showCameraError()
                }
            } catch (e: Exception) {
                showCameraError()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun showCameraError() {
        if (finished) return
        binding.tvFaceStatus.setText(R.string.face_error)
        binding.tvEyeHint.text =
            "Используйте аварийное отключение внизу экрана"
    }

    private fun completeByFace() {
        if (finished) return
        finished = true

        binding.tvFaceStatus.setText(R.string.face_success)
        binding.eyeProgress.progress = binding.eyeProgress.max

        SleepTracker(this).onFaceVerified()
        AlarmService.stop(this)

        Toast.makeText(
            this,
            R.string.face_success,
            Toast.LENGTH_SHORT
        ).show()

        finish()
    }

    private fun completeByEmergency() {
        if (finished) return
        finished = true

        SleepTracker(this).onEmergencyStop()
        AlarmService.stop(this)

        finish()
    }

    override fun onDestroy() {
        if (::analyzer.isInitialized) {
            analyzer.close()
        }

        try {
            cameraProvider?.unbindAll()
        } catch (e: Exception) {
        }

        if (::cameraExecutor.isInitialized) {
            cameraExecutor.shutdown()
        }

        super.onDestroy()
    }
}
