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
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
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
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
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

    private lateinit var tvHeaderBadge: TextView
    private lateinit var tvTodayCount: TextView

    private lateinit var previewView: androidx.camera.view.PreviewView
    private lateinit var mapView: MapView
    private lateinit var tvLocationInfo: TextView
    private lateinit var etDoctorName: EditText
    private lateinit var etVisitNotes: EditText

    private lateinit var spCategory: Spinner
    private lateinit var etDirName: EditText
    private lateinit var etDirPhone: EditText
    private lateinit var etDirLocation: EditText
    private lateinit var etDirSearch: EditText
    private lateinit var tvDirList: TextView

    private lateinit var spPlanType: Spinner
    private lateinit var etPlanDate: EditText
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
        if (uri != null) shareUriToWhatsApp(uri, "Visiting Card", "com.whatsapp")
    }

    private val pickCampPosterLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val msg = pendingCampText ?: "Medical Camp Notice"
        if (uri != null) shareUriToWhatsApp(uri, msg, "com.whatsapp")
        else shareTextToWhatsApp(msg, "com.whatsapp")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        setContentView(R.layout.activity_main)

        panelVisit = findViewById(R.id.panelVisit)
        panelDir = findViewById(R.id.panelDir)
        panelPlans = findViewById(R.id.panelPlans)
        panelReports = findViewById(R.id.panelReports)

        tvHeaderBadge = findViewById(R.id.tvHeaderBadge)
        tvTodayCount = findViewById(R.id.tvTodayCount)

        previewView = findViewById(R.id.previewView)
        mapView = findViewById(R.id.mapView)
        tvLocationInfo = findViewById(R.id.tvLocationInfo)
        etDoctorName = findViewById(R.id.etDoctorName)
        etVisitNotes = findViewById(R.id.etVisitNotes)

        spCategory = findViewById(R.id.spCategory)
        etDirName = findViewById(R.id.etDirName)
        etDirPhone = findViewById(R.id.etDirPhone)
        etDirLocation = findViewById(R.id.etDirLocation)
        etDirSearch = findViewById(R.id.etDirSearch)
        tvDirList = findViewById(R.id.tvDirList)

        spPlanType = findViewById(R.id.spPlanType)
        etPlanDate = findViewById(R.id.etPlanDate)
        etDailyPlan = findViewById(R.id.etDailyPlan)
        tvSavedPlans = findViewById(R.id.tvSavedPlans)

        tvReportPreview = findViewById(R.id.tvReportPreview)
        etCampNotice = findViewById(R.id.etCampNotice)

        val todayStr = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())
        etPlanDate.setText(todayStr)

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_visit -> showTab(panelVisit)
                R.id.nav_dir -> { showTab(panelDir); loadDirectory() }
                R.id.nav_plans -> { showTab(panelPlans); loadSavedPlans() }
                R.id.nav_reports -> { showTab(panelReports); loadReportsPreview() }
            }
            true
        }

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

        etDirSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = loadDirectory()
            override fun afterTextChanged(s: Editable?) {}
        })

        findViewById<MaterialButton>(R.id.btnCaptureShare).setOnClickListener { captureAndShare("com.whatsapp") }
        findViewById<MaterialButton>(R.id.btnShareWaBusiness).setOnClickListener { captureAndShare("com.whatsapp.w4b") }

        findViewById<MaterialButton>(R.id.btnFillGps).setOnClickListener {
            val loc = currentLocation
            if (loc != null) etDirLocation.setText("https://maps.google.com/?q=${loc.latitude},${loc.longitude}")
            else Toast.makeText(this, "GPS not fixed yet", Toast.LENGTH_SHORT).show()
        }
        findViewById<MaterialButton>(R.id.btnSaveDir).setOnClickListener { saveDirectoryEntry() }
        findViewById<MaterialButton>(R.id.btnClearDir).setOnClickListener {
            val cat = categories[spCategory.selectedItemPosition]
            getPrefs().edit().remove("dir_$cat").apply()
            loadDirectory()
            Toast.makeText(this, "$cat cleared", Toast.LENGTH_SHORT).show()
        }
        findViewById<MaterialButton>(R.id.btnShareDirList).setOnClickListener {
            val cat = categories[spCategory.selectedItemPosition]
            val listText = getPrefs().getString("dir_$cat", "") ?: ""
            if (listText.isBlank()) Toast.makeText(this, "No $cat entries yet", Toast.LENGTH_SHORT).show()
            else shareTextToWhatsApp("*$cat Details*\n$listText", "com.whatsapp")
        }

        findViewById<MaterialButton>(R.id.btnSavePlan).setOnClickListener { savePlan() }
        findViewById<MaterialButton>(R.id.btnSharePlan).setOnClickListener {
            val dateVal = etPlanDate.text.toString().trim().ifEmpty { todayStr }
            val text = etDailyPlan.text.toString().trim().ifEmpty {
                getPrefs().getString("saved_plans", "") ?: ""
            }
            if (text.isBlank()) Toast.makeText(this, "No plan to share", Toast.LENGTH_SHORT).show()
            else shareTextToWhatsApp("*Visiting Plan ($dateVal)*\n$text", "com.whatsapp")
        }

        findViewById<MaterialButton>(R.id.btnShareDailyReport).setOnClickListener {
            shareTextToWhatsApp(buildReport(isWeekly = false), "com.whatsapp")
        }
        findViewById<MaterialButton>(R.id.btnShareWeeklyReport).setOnClickListener {
            shareTextToWhatsApp(buildReport(isWeekly = true), "com.whatsapp")
        }
        findViewById<MaterialButton>(R.id.btnShareVisitingCard).setOnClickListener { pickCardLauncher.launch("image/*") }
        findViewById<MaterialButton>(R.id.btnShareCampNotice).setOnClickListener {
            pendingCampText = etCampNotice.text.toString().trim().ifEmpty { "Medical Camp Notice" }
            pickCampPosterLauncher.launch("image/*")
        }

        ensurePermissions()
        updateTodayCounter()
        loadReportsPreview()
    }

    private fun getPrefs() = getSharedPreferences("doctors_visit_v3", MODE_PRIVATE)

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
                val pt = GeoPoint(loc.latitude, loc.longitude)
                mapView.controller.setCenter(pt)
                mapView.overlays.clear()
                val marker = Marker(mapView).apply {
                    position = pt
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = "Current Location"
                }
                mapView.overlays.add(marker)
                mapView.invalidate()

                try {
                    @Suppress("DEPRECATION")
                    val list = Geocoder(this, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)
                    if (!list.isNullOrEmpty()) currentAddress = list[0].getAddressLine(0) ?: "GPS Area"
                } catch (_: Exception) {}

                tvHeaderBadge.text = "GPS Ready (±${loc.accuracy.toInt()}m)"
                tvLocationInfo.text = String.format(
                    Locale.US, "%.5f, %.5f | %s", loc.latitude, loc.longitude, currentAddress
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
                updateTodayCounter()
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

    private fun updateTodayCounter() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val count = (getPrefs().getString("visit_logs", "") ?: "")
            .lines().count { it.startsWith(today) }
        tvTodayCount.text = "Today: $count"
    }

    private fun stampPhoto(rawFile: File, shareDir: File): File {
        val original = BitmapFactory.decodeFile(rawFile.absolutePath)
        val mutable = original.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)

        val w = mutable.width.toFloat()
        val h = mutable.height.toFloat()

        val barHeight = (w * 0.28f).coerceIn(260f, h * 0.30f)
        val barTop = h - barHeight

        canvas.drawRect(
            0f,
            barTop,
            w,
            h,
            Paint().apply { color = Color.parseColor("#E60B3B2E") }
        )

        val mapBmp = Bitmap.createBitmap(
            mapView.width.coerceAtLeast(1),
            mapView.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        mapView.draw(Canvas(mapBmp))
        val pad = (w * 0.025f).coerceAtLeast(24f)
        val thumbSize = (barHeight - pad * 2f).coerceAtLeast(140f).toInt()
        val scaledMap = Bitmap.createScaledBitmap(mapBmp, thumbSize, thumbSize, true)
        canvas.drawBitmap(scaledMap, pad, barTop + (barHeight - thumbSize) / 2f, null)

        val textX = pad + thumbSize + pad
        val maxTextWidth = (w - textX - pad).coerceAtLeast(200f)

        val title = etDoctorName.text.toString().ifBlank { "Doctor Visit" }
        val timeStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val loc = currentLocation
        val coordText = if (loc != null) {
            String.format(Locale.US, "%.5f, %.5f (±%.0fm)", loc.latitude, loc.longitude, loc.accuracy)
        } else {
            "GPS not fixed"
        }

        val titlePaint = Paint().apply {
            color = Color.WHITE
            textSize = (w * 0.048f).coerceIn(42f, 92f)
            isAntiAlias = true
            isFakeBoldText = true
        }
        val addrPaint = Paint().apply {
            color = Color.parseColor("#E8F5EE")
            textSize = (w * 0.034f).coerceIn(32f, 66f)
            isAntiAlias = true
        }
        val metaPaint = Paint().apply {
            color = Color.parseColor("#C8E6D8")
            textSize = (w * 0.031f).coerceIn(30f, 60f)
            isAntiAlias = true
        }

        val addrLines = wrapText(currentAddress, addrPaint, maxTextWidth, maxLines = 2)

        var y = barTop + titlePaint.textSize + (pad * 0.4f)
        canvas.drawText(ellipsizeText(title, titlePaint, maxTextWidth), textX, y, titlePaint)

        for (line in addrLines) {
            y += addrPaint.textSize * 1.25f
            canvas.drawText(line, textX, y, addrPaint)
        }

        y += metaPaint.textSize * 1.35f
        canvas.drawText(ellipsizeText("$coordText | $timeStr", metaPaint, maxTextWidth), textX, y, metaPaint)

        val outFile = File(shareDir, "visit_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { mutable.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return outFile
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + "...") > maxWidth) {
            end--
        }
        return if (end > 0) text.substring(0, end) + "..." else ""
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
                if (lines.size == maxLines) break
            }
        }
        if (lines.size < maxLines && current.isNotEmpty()) {
            lines.add(current)
        }
        if (lines.size == maxLines && words.joinToString(" ") != lines.joinToString(" ")) {
            lines[maxLines - 1] = ellipsizeText(lines[maxLines - 1], paint, maxWidth)
        }
        return lines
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
        val query = etDirSearch.text.toString().trim().lowercase(Locale.getDefault())
        val lines = (getPrefs().getString("dir_$cat", "") ?: "").lines().filter { it.isNotBlank() }
        val filtered = if (query.isEmpty()) lines else lines.filter { it.lowercase(Locale.getDefault()).contains(query) }
        tvDirList.text = if (filtered.isEmpty()) "No $cat entries found." else filtered.joinToString("\n")
    }

    private fun savePlan() {
        val text = etDailyPlan.text.toString().trim()
        if (text.isEmpty()) { Toast.makeText(this, "Paste plan text first", Toast.LENGTH_SHORT).show(); return }
        val type = planTypes[spPlanType.selectedItemPosition]
        val planDate = etPlanDate.text.toString().trim().ifEmpty {
            SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())
        }
        val existing = getPrefs().getString("saved_plans", "") ?: ""
        getPrefs().edit().putString("saved_plans", "[$type | $planDate]\n$text\n\n$existing").apply()
        etDailyPlan.text.clear()
        loadSavedPlans()
        Toast.makeText(this, "$type saved ($planDate)", Toast.LENGTH_SHORT).show()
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
