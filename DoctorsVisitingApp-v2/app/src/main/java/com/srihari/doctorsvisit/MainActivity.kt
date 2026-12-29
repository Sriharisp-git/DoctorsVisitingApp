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
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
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

    private lateinit var panelVisit: LinearLayout
    private lateinit var panelDir: LinearLayout
    private lateinit var panelPlans: LinearLayout
    private lateinit var panelReports: LinearLayout

    private lateinit var previewView: androidx.camera.view.PreviewView
    private lateinit var mapView: MapView
    private lateinit var tvLocationInfo: TextView
    private lateinit var etDoctorName: EditText
    private lateinit var etVisitNotes: EditText

    private lateinit var spCategory: Spinner
    private lateinit var etDirName: EditText
    private lateinit var etDirPhone: EditText
    private lateinit var etDirLocation: EditText
    private lateinit var tvDirList: TextView

    private lateinit var spPlanType: Spinner
    private lateinit var etDailyPlan: EditText
    private lateinit var tvSavedPlans: TextView

    private lateinit var tvReportPreview: TextView
    private lateinit var etCampNotice: EditText

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var imageCapture: ImageCapture? = null
    private var currentLocation: Location? = null
    private var currentAddress: String = "Location unavailable"
    private var pendingCampText: String? = null

    private val categories = listOf(
        "Doctors", "Visiting Places", "Ambulance", "Companies", "Medical Shops"
    )
    private val planTypes = listOf("Daily Plan", "Weekly Plan")

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.CAMERA] == true) startCamera()
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) fetchLocation()
    }

    private val pickCardLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            shareUriToWhatsApp(uri, "Visiting Card", "com.whatsapp")
        }
    }

    private val pickCampPosterLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val msg = pendingCampText ?: "Medical Camp Notice"
        if (uri != null) {
            shareUriToWhatsApp(uri, msg, "com.whatsapp")
        } else {
            shareTextToWhatsApp(msg, "com.whatsapp")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_main)

        panelVisit = findViewById(R.id.panelVisit)
        panelDir = findViewById(R.id.panelDir)
        panelPlans = findViewById(R.id.panelPlans)
        panelReports = findViewById(R.id.panelReports)

        previewView = findViewById(R.id.previewView)
        mapView = findViewById(R.id.mapView)
        tvLocationInfo = findViewById(R.id.tvLocationInfo)
        etDoctorName = findViewById(R.id.etDoctorName)
        etVisitNotes = findViewById(R.id.etVisitNotes)

        spCategory = findViewById(R.id.spCategory)
        etDirName = findViewById(R.id.etDirName)
        etDirPhone = findViewById(R.id.etDirPhone)
        etDirLocation = findViewById(R.id.etDirLocation)
        tvDirList = findViewById(R.id.tvDirList)

        spPlanType = findViewById(R.id.spPlanType)
        etDailyPlan = findViewById(R.id.etDailyPlan)
        tvSavedPlans = findViewById(R.id.tvSavedPlans)

        tvReportPreview = findViewById(R.id.tvReportPreview)
        etCampNotice = findViewById(R.id.etCampNotice)

        findViewById<Button>(R.id.tabVisit).setOnClickListener { showTab(panelVisit) }
        findViewById<Button>(R.id.tabDir).setOnClickListener { showTab(panelDir); loadDirectory() }
        findViewById<Button>(R.id.tabPlans).setOnClickListener { showTab(panelPlans); loadSavedPlans() }
        findViewById<Button>(R.id.tabReports).setOnClickListener { showTab(panelReports); loadReportsPreview() }

        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.0)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        spCategory.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, categories)
        spCategory.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) = loadDirectory()
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        spPlanType.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, planTypes)

        findViewById<Button>(R.id.btnCaptureShare).setOnClickListener { captureAndShare("com.whatsapp") }
        findViewById<Button>(R.id.btnShareWaBusiness).setOnClickListener { captureAndShare("com.whatsapp.w4b") }

        findViewById<Button>(R.id.btnFillGps).setOnClickListener {
            val loc = currentLocation
            if (loc != null) {
                etDirLocation.setText("https://maps.google.com/?q=${loc.latitude},${loc.longitude} ($currentAddress)")
            } else {
                Toast.makeText(this, "GPS not fixed yet", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<Button>(R.id.btnSaveDir).setOnClickListener { saveDirectoryEntry() }
        findViewById<Button>(R.id.btnShareDirList).setOnClickListener {
            val cat = categories[spCategory.selectedItemPosition]
            val listText = getPrefs().getString("dir_$cat", "") ?: ""
            if (listText.isBlank()) {
                Toast.makeText(this, "No $cat entries yet", Toast.LENGTH_SHORT).show()
            } else {
                shareTextToWhatsApp("*$cat Details*\n$listText", "com.whatsapp")
            }
        }

        findViewById<Button>(R.id.btnSavePlan).setOnClickListener { savePlan() }
        findViewById<Button>(R.id.btnSharePlan).setOnClickListener {
            val text = etDailyPlan.text.toString().trim().ifEmpty {
                getPrefs().getString("saved_plans", "") ?: ""
            }
            if (text.isBlank()) Toast.makeText(this, "No plan to share", Toast.LENGTH_SHORT).show()
            else shareTextToWhatsApp("*Visiting Plan*\n$text", "com.whatsapp")
        }

        findViewById<Button>(R.id.btnShareDailyReport).setOnClickListener {
            val rep = buildReport(isWeekly = false)
            shareTextToWhatsApp(rep, "com.whatsapp")
        }
        findViewById<Button>(R.id.btnShareWeeklyReport).setOnClickListener {
            val rep = buildReport(isWeekly = true)
            shareTextToWhatsApp(rep, "com.whatsapp")
        }
        findViewById<Button>(R.id.btnShareVisitingCard).setOnClickListener {
            pickCardLauncher.launch("image/*")
        }
        findViewById<Button>(R.id.btnShareCampNotice).setOnClickListener {
            pendingCampText = etCampNotice.text.toString().trim().ifEmpty { "Medical Camp Notice" }
            pickCampPosterLauncher.launch("image/*")
        }

        ensurePermissions()
        loadReportsPreview()
    }

    private fun getPrefs() = getSharedPreferences("doctors_visit_v2", MODE_PRIVATE)

    private fun showTab(target: View) {
        panelVisit.visibility = View.GONE
        panelDir.visibility = View.GONE
        panelPlans.visibility = View.GONE
        panelReports.visibility = View.GONE
        target.visibility = View.VISIBLE
    }

    private fun ensurePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
        else { startCamera(); fetchLocation() }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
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
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                currentLocation = loc
                mapView.controller.setCenter(GeoPoint(loc.latitude, loc.longitude))
                try {
                    @Suppress("DEPRECATION")
                    val list = Geocoder(this, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)
                    if (!list.isNullOrEmpty()) currentAddress = list[0].getAddressLine(0) ?: "GPS Area"
                } catch (_: Exception) {}
                tvLocationInfo.text = String.format(
                    Locale.US, "%.5f, %.5f (±%.0fm) | %s",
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
                logVisit()
                val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", stampedFile)
                val title = etDoctorName.text.toString().ifBlank { "Doctor Visit" }
                val notes = etVisitNotes.text.toString().trim()
                val loc = currentLocation
                val mapsLink = if (loc != null) "https://maps.google.com/?q=${loc.latitude},${loc.longitude}" else ""
                val caption = buildString {
                    appendLine("Visit: $title")
                    if (notes.isNotEmpty()) appendLine("Notes: $notes")
                    appendLine("Location: $currentAddress")
                    if (mapsLink.isNotEmpty()) appendLine("Map: $mapsLink")
                }.trim()
                shareUriToWhatsApp(uri, caption, waPackage)
            }

            override fun onError(exception: ImageCaptureException) {
                Toast.makeText(this@MainActivity, "Capture failed: ${exception.message}", Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun logVisit() {
        val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val timeStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val title = etDoctorName.text.toString().ifBlank { "Doctor Visit" }
        val notes = etVisitNotes.text.toString().trim()
        val entry = "$dayKey | $timeStr | $title | $currentAddress" + (if (notes.isNotEmpty()) " | $notes" else "")
        val existing = getPrefs().getString("visit_logs", "") ?: ""
        getPrefs().edit().putString("visit_logs", "$entry\n$existing").apply()
    }

    private fun stampPhoto(rawFile: File, shareDir: File): File {
        val original = BitmapFactory.decodeFile(rawFile.absolutePath)
        val mutable = original.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)

        val barHeight = (mutable.height * 0.20f).toInt().coerceAtLeast(180)
        val barTop = mutable.height - barHeight
        canvas.drawRect(0f, barTop.toFloat(), mutable.width.toFloat(), mutable.height.toFloat(),
            Paint().apply { color = Color.parseColor("#CC0F3D2E") })

        val mapBmp = Bitmap.createBitmap(mapView.width.coerceAtLeast(1), mapView.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        mapView.draw(Canvas(mapBmp))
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
        val coordText = if (loc != null) String.format(Locale.US, "%.5f, %.5f (±%.0fm)", loc.latitude, loc.longitude, loc.accuracy) else "GPS not fixed"

        val textX = pad + thumbSize + 24f
        canvas.drawText(title, textX, barTop + 48f, textPaint)
        textPaint.textSize *= 0.75f
        canvas.drawText(currentAddress.take(55), textX, barTop + 92f, textPaint)
        canvas.drawText("$coordText | $timeStr", textX, barTop + 132f, textPaint)

        val outFile = File(shareDir, "visit_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { mutable.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return outFile
    }

    private fun saveDirectoryEntry() {
        val cat = categories[spCategory.selectedItemPosition]
        val name = etDirName.text.toString().trim()
        val phone = etDirPhone.text.toString().trim()
        val loc = etDirLocation.text.toString().trim()
        if (name.isEmpty()) { Toast.makeText(this, "Enter name", Toast.LENGTH_SHORT).show(); return }
        val entry = "• $name | Ph: $phone | $loc"
        val existing = getPrefs().getString("dir_$cat", "") ?: ""
        getPrefs().edit().putString("dir_$cat", "$entry\n$existing").apply()
        etDirName.text.clear(); etDirPhone.text.clear(); etDirLocation.text.clear()
        loadDirectory()
        Toast.makeText(this, "Saved under $cat", Toast.LENGTH_SHORT).show()
    }

    private fun loadDirectory() {
        val cat = categories[spCategory.selectedItemPosition]
        val list = getPrefs().getString("dir_$cat", "") ?: ""
        tvDirList.text = if (list.isBlank()) "No $cat saved yet." else list
    }

    private fun savePlan() {
        val text = etDailyPlan.text.toString().trim()
        if (text.isEmpty()) { Toast.makeText(this, "Paste plan text first", Toast.LENGTH_SHORT).show(); return }
        val type = planTypes[spPlanType.selectedItemPosition]
        val stamp = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()).format(Date())
        val existing = getPrefs().getString("saved_plans", "") ?: ""
        getPrefs().edit().putString("saved_plans", "--- $type ($stamp) ---\n$text\n\n$existing").apply()
        etDailyPlan.text.clear()
        loadSavedPlans()
        Toast.makeText(this, "$type saved", Toast.LENGTH_SHORT).show()
    }

    private fun loadSavedPlans() {
        val saved = getPrefs().getString("saved_plans", "") ?: ""
        tvSavedPlans.text = if (saved.isBlank()) "No saved plans yet." else saved
    }

    private fun buildReport(isWeekly: Boolean): String {
        val logs = (getPrefs().getString("visit_logs", "") ?: "").lines().filter { it.isNotBlank() }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val filtered = if (isWeekly) logs.take(50) else logs.filter { it.startsWith(today) }
        val header = if (isWeekly) "*Weekly Visit Report*" else "*Daily Visit Report ($today)*"
        return if (filtered.isEmpty()) "$header\nNo visits logged." else "$header\n" + filtered.joinToString("\n")
    }

    private fun loadReportsPreview() {
        tvReportPreview.text = buildReport(isWeekly = false) + "\n\n" + buildReport(isWeekly = true)
    }

    private fun shareUriToWhatsApp(uri: Uri, caption: String, waPackage: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            setPackage(waPackage)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, caption)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(fallback, "Share via"))
        }
    }

    private fun shareTextToWhatsApp(text: String, waPackage: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage(waPackage)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            startActivity(Intent.createChooser(fallback, "Share via"))
        }
    }
}
