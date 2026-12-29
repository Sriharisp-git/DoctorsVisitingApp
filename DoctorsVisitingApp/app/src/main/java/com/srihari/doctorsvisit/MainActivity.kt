package com.srihari.doctorsvisit

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.location.Geocoder
import android.location.Location
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: androidx.camera.view.PreviewView
    private lateinit var mapView: MapView
    private lateinit var tvLocationInfo: TextView
    private lateinit var etDoctorName: EditText
    private lateinit var etDailyPlan: EditText
    private lateinit var tvSavedPlans: TextView
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var imageCapture: ImageCapture? = null
    private var currentLocation: Location? = null
    private var currentAddress: String = "Location unavailable"

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val camOk = grants[Manifest.permission.CAMERA] == true
        val locOk = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (camOk) startCamera()
        if (locOk) fetchLocation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        mapView = findViewById(R.id.mapView)
        tvLocationInfo = findViewById(R.id.tvLocationInfo)
        etDoctorName = findViewById(R.id.etDoctorName)
        etDailyPlan = findViewById(R.id.etDailyPlan)
        tvSavedPlans = findViewById(R.id.tvSavedPlans)

        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.0)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        findViewById<Button>(R.id.btnCaptureShare).setOnClickListener {
            captureAndShare("com.whatsapp")
        }
        findViewById<Button>(R.id.btnShareWaBusiness).setOnClickListener {
            captureAndShare("com.whatsapp.w4b")
        }
        findViewById<Button>(R.id.btnSavePlan).setOnClickListener {
            saveDailyPlan()
        }

        loadSavedPlans()
        ensurePermissions()
    }

    private fun ensurePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            startCamera()
            fetchLocation()
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder().build()
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
            } catch (e: Exception) {
                Toast.makeText(this, "Camera error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun fetchLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                currentLocation = loc
                val point = GeoPoint(loc.latitude, loc.longitude)
                mapView.controller.setCenter(point)
                try {
                    val geocoder = Geocoder(this, Locale.getDefault())
                    @Suppress("DEPRECATION")
                    val list = geocoder.getFromLocation(loc.latitude, loc.longitude, 1)
                    if (!list.isNullOrEmpty()) {
                        currentAddress = list[0].getAddressLine(0) ?: "GPS Area"
                    }
                } catch (_: Exception) {
                }
                tvLocationInfo.text = String.format(
                    Locale.US,
                    "%.5f, %.5f (±%.0fm) | %s",
                    loc.latitude, loc.longitude, loc.accuracy, currentAddress
                )
            }
        }
    }

    private fun captureAndShare(waPackage: String) {
        val capture = imageCapture ?: return
        val shareDir = File(cacheDir, "share").apply { mkdirs() }
        val rawFile = File(shareDir, "raw_visit.jpg")
        val output = ImageCapture.OutputFileOptions.Builder(rawFile).build()

        capture.takePicture(output, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val stampedFile = stampPhoto(rawFile, shareDir)
                shareToWhatsApp(stampedFile, waPackage)
            }

            override fun onError(exception: ImageCaptureException) {
                Toast.makeText(this@MainActivity, "Capture failed: ${exception.message}", Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun stampPhoto(rawFile: File, shareDir: File): File {
        val original = BitmapFactory.decodeFile(rawFile.absolutePath)
        val mutable = original.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)

        val barHeight = (mutable.height * 0.20f).toInt().coerceAtLeast(180)
        val barTop = mutable.height - barHeight

        val barPaint = Paint().apply { color = Color.parseColor("#CC0F3D2E") }
        canvas.drawRect(0f, barTop.toFloat(), mutable.width.toFloat(), mutable.height.toFloat(), barPaint)

        // Mini map snapshot from MapView
        mapView.isDrawingCacheEnabled = true
        val mapBmp = Bitmap.createBitmap(mapView.width.coerceAtLeast(1), mapView.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val mapCanvas = Canvas(mapBmp)
        mapView.draw(mapCanvas)
        val thumbSize = (barHeight * 0.78f).toInt()
        val scaledMap = Bitmap.createScaledBitmap(mapBmp, thumbSize, thumbSize, true)
        val pad = 20f
        canvas.drawBitmap(scaledMap, pad, barTop + (barHeight - thumbSize) / 2f, null)

        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = (barHeight * 0.16f).coerceIn(24f, 44f)
            isAntiAlias = true
        }
        val title = etDoctorName.text.toString().ifBlank { "Doctor Visit" }
        val timeStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val loc = currentLocation
        val coordText = if (loc != null) {
            String.format(Locale.US, "%.5f, %.5f (±%.0fm)", loc.latitude, loc.longitude, loc.accuracy)
        } else {
            "GPS not fixed"
        }

        val textX = pad + thumbSize + 24f
        canvas.drawText(title, textX, barTop + 48f, textPaint)
        textPaint.textSize *= 0.75f
        canvas.drawText(currentAddress.take(55), textX, barTop + 92f, textPaint)
        canvas.drawText("$coordText | $timeStr", textX, barTop + 132f, textPaint)

        val outFile = File(shareDir, "visit_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { fos ->
            mutable.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        return outFile
    }

    private fun shareToWhatsApp(file: File, waPackage: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val title = etDoctorName.text.toString().ifBlank { "Doctor Visit" }
        val loc = currentLocation
        val mapsLink = if (loc != null) {
            "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
        } else {
            ""
        }
        val caption = buildString {
            appendLine("Visit: $title")
            appendLine("Location: $currentAddress")
            if (mapsLink.isNotEmpty()) appendLine("Map: $mapsLink")
        }.trim()

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            setPackage(waPackage)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, caption)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(fallback, "Share Visit Photo"))
        }
    }

    private fun saveDailyPlan() {
        val text = etDailyPlan.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "Paste a daily plan first", Toast.LENGTH_SHORT).show()
            return
        }
        val prefs = getSharedPreferences("plans_store", MODE_PRIVATE)
        val existing = prefs.getString("saved_plans", "") ?: ""
        val stamp = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()).format(Date())
        val updated = "--- $stamp ---
$text

$existing"
        prefs.edit().putString("saved_plans", updated).apply()
        etDailyPlan.text.clear()
        loadSavedPlans()
        Toast.makeText(this, "Plan saved", Toast.LENGTH_SHORT).show()
    }

    private fun loadSavedPlans() {
        val prefs = getSharedPreferences("plans_store", MODE_PRIVATE)
        val saved = prefs.getString("saved_plans", "") ?: ""
        tvSavedPlans.text = if (saved.isBlank()) "No saved plans yet." else saved
    }
}
