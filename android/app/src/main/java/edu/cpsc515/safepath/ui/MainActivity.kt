package edu.cpsc515.safepath.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.gson.Gson
import edu.cpsc515.safepath.R
import edu.cpsc515.safepath.data.model.*
import edu.cpsc515.safepath.metrics.MobileComputingMetricsManager
import edu.cpsc515.safepath.navigation.SafeRoutePathfinder
import edu.cpsc515.safepath.network.SafePathApiClient
import edu.cpsc515.safepath.service.LocationTrackingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * MainActivity - Dual Student & Admin Mobile Command Center
 * CPSC 515 Mobile Computing
 * Team: Daniel Wu, Johan Liman, Jie Chen, Yu-Cheng Chang, Siling Liu
 */
class MainActivity : AppCompatActivity() {

    private lateinit var mapWebView: WebView
    private lateinit var adminMapWebView: WebView
    private lateinit var metricsManager: MobileComputingMetricsManager
    private lateinit var apiClient: SafePathApiClient
    private lateinit var pathfinder: SafeRoutePathfinder

    // Segmented Role Switcher Tabs
    private lateinit var tabStudentPanel: Button
    private lateinit var tabAdminPanel: Button
    private lateinit var layoutStudentPanel: View
    private lateinit var layoutAdminPanel: View

    // Student UI elements
    private lateinit var tvSafetyBadge: TextView
    private lateinit var tvNetworkState: TextView
    private lateinit var tvGpsAccuracy: TextView
    private lateinit var tvLatency: TextView
    private lateinit var tvBattery: TextView
    private lateinit var layoutEmergencyBanner: View
    private lateinit var tvEmergencyTitle: TextView
    private lateinit var tvEmergencyDirectives: TextView
    private lateinit var tvSafeRouteInfo: TextView
    private lateinit var switchAccessibility: SwitchCompat
    private lateinit var btnMoveToSafeZone: Button
    private lateinit var btnMoveAllToSafeZone: Button
    private lateinit var bottomControlCard: View

    // Google Maps Turn-by-Turn Navigation Overlay elements
    private lateinit var gmapsNavOverlay: View
    private lateinit var tvNavOverlayArrow: TextView
    private lateinit var tvNavOverlayDestName: TextView
    private lateinit var tvNavOverlayThen: TextView
    private lateinit var btnNavCompass: View
    private lateinit var btnNavSearch: View
    private lateinit var btnNavSpeaker: View
    private lateinit var btnNavRoutes: View
    private lateinit var tvNavDockEta: TextView
    private lateinit var tvNavDockDistClock: TextView
    private lateinit var btnNavDockSparkle: View
    private lateinit var btnNavDockExit: Button

    // Student Chips (Daniel, Johan, Jie, Yu, Siling)
    private lateinit var chipDaniel: Button
    private lateinit var chipJohan: Button
    private lateinit var chipJie: Button
    private lateinit var chipYuCheng: Button
    private lateinit var chipSiling: Button

    // Admin UI elements
    private lateinit var btnScenarioChem: Button
    private lateinit var btnScenarioWildfire: Button
    private lateinit var btnScenarioQuake: Button
    private lateinit var btnScenarioFlood: Button
    private lateinit var tvAdminCenterGps: TextView
    private lateinit var cardAdminActiveAlerts: View
    private lateinit var tvAdminActiveAlertsHeader: TextView
    private lateinit var tvAdminActiveAlertsDetails: TextView
    private lateinit var spinnerAdminCategory: Spinner
    private lateinit var spinnerAdminSeverity: Spinner
    private lateinit var tvAdminRadiusLabel: TextView
    private lateinit var seekBarAdminRadius: SeekBar
    private lateinit var etAdminInstructions: EditText
    private lateinit var btnAdminBroadcast: Button
    private lateinit var btnAdminClear: Button
    private lateinit var btnAdminResetFleet: Button

    // Fleet Status Container & Title
    private lateinit var tvAdminFleetTitle: TextView
    private lateinit var layoutAdminFleetContainer: LinearLayout

    // Admin Pin & Radius State
    private var adminLat: Double = 33.8800
    private var adminLng: Double = -117.8860
    private var adminRadius: Double = 200.0
    private var isAdminMapLoaded: Boolean = false
    private var isSyncingAdminControls: Boolean = false

    companion object {
        const val EXTRA_ROLE = "extra_role"
        const val EXTRA_EMAIL = "extra_email"
        const val EXTRA_NAME = "extra_name"
        const val EXTRA_LAT = "extra_lat"
        const val EXTRA_LNG = "extra_lng"
    }

    private var loggedRole: String = "Student"
    private var loggedEmail: String = "johaliman@csu.fullerton.edu"
    private var loggedName: String = "Johan"
    private var loggedLat: Double = 33.8802
    private var loggedLng: Double = -117.8858

    // 5 Campus Students (Exact accounts requested, aligned with Student chips & Fleet list)
    data class StudentState(
        val email: String,
        var name: String,
        var lat: Double,
        var lng: Double,
        var inHazard: Boolean = false,
        var proximityWarning: Boolean = false,
        var serverStatus: String = "NORMAL",
        var distanceMeters: Int = 0,
        var estMinutes: Int = 0,
        var targetHaven: String = ""
    )

    private val emailAliases = mapOf(
        "johan.liman@csu.fullerton.edu" to "johaliman@csu.fullerton.edu",
        "johanliman@csu.fullerton.edu" to "johaliman@csu.fullerton.edu",
        "johanliman" to "johaliman@csu.fullerton.edu",
        "daniel.wu@csu.fullerton.edu" to "d.wu@csu.fullerton.edu",
        "danielwu@csu.fullerton.edu" to "d.wu@csu.fullerton.edu",
        "jie.chen@csu.fullerton.edu" to "jchen102951@csu.fullerton.edu",
        "jiechen@csu.fullerton.edu" to "jchen102951@csu.fullerton.edu",
        "yucheng.chang@csu.fullerton.edu" to "yu-cheng.chang@csu.fullerton.edu",
        "yuchengchang@csu.fullerton.edu" to "yu-cheng.chang@csu.fullerton.edu",
        "yu.chang@csu.fullerton.edu" to "yu-cheng.chang@csu.fullerton.edu",
        "siling.liu@csu.fullerton.edu" to "siling313@csu.fullerton.edu",
        "silingliu@csu.fullerton.edu" to "siling313@csu.fullerton.edu"
    )

    private fun resolveCanonicalEmail(rawEmail: String): String {
        val norm = rawEmail.trim().lowercase()
        return emailAliases[norm] ?: norm
    }

    private val students = mutableListOf(
        StudentState("d.wu@csu.fullerton.edu", "Daniel", 33.8813, -117.8854),
        StudentState("johaliman@csu.fullerton.edu", "Johan", 33.8802, -117.8858),
        StudentState("jchen102951@csu.fullerton.edu", "Jie", 33.8829, -117.8828),
        StudentState("yu-cheng.chang@csu.fullerton.edu", "Yu", 33.8820, -117.8885),
        StudentState("siling313@csu.fullerton.edu", "Siling", 33.8835, -117.8870)
    )

    private val alertCategoryList = listOf(
        "☣️ Hazardous Materials",
        "🔥 Wildfire",
        "🏚️ Earthquake",
        "🌊 Tsunami",
        "☀️ Extreme Heat",
        "🌧️ Flash Flood",
        "⚡ Thunderstorm",
        "💨 High Wind",
        "🌋 Volcano",
        "🌫️ Air Quality",
        "☢️ Radiation Threat",
        "🏥 Public Health Emergency"
    )

    private val severityLevels = listOf("CRITICAL", "WARNING", "ADVISORY")

    private var activeStudentIndex = 0
    private var isMapLoaded = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var moveRunnable: Runnable? = null
    private var moveAllRunnable: Runnable? = null
    private val gson = Gson()
    private var sseSubscription: SafePathApiClient.SseSubscription? = null
    private var lastAdminFitAlertSignature: String? = null
    private var lastServerLatencyMs: Long = 14L

    // Simulation & Safe Zones
    private val activeAlerts = mutableListOf<EmergencyAlert>()
    private val safeZones = mutableListOf<SafeZone>()
    private val walkwayNodes = mutableListOf<WalkwayNode>()
    private val walkwayEdges = mutableListOf<WalkwayEdge>()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            startLocationService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        metricsManager = MobileComputingMetricsManager(this)
        apiClient = SafePathApiClient()

        initCampusData()
        pathfinder = SafeRoutePathfinder(walkwayNodes, walkwayEdges, safeZones)

        loggedRole = intent.getStringExtra(EXTRA_ROLE) ?: "Student"
        loggedEmail = resolveCanonicalEmail(intent.getStringExtra(EXTRA_EMAIL) ?: "johaliman@csu.fullerton.edu")
        loggedName = intent.getStringExtra(EXTRA_NAME) ?: "Johan"
        loggedLat = intent.getDoubleExtra(EXTRA_LAT, 33.8802)
        loggedLng = intent.getDoubleExtra(EXTRA_LNG, -117.8858)

        if (!loggedRole.equals("Admin", ignoreCase = true)) {
            val existingIndex = students.indexOfFirst {
                it.email.equals(loggedEmail, ignoreCase = true)
            }
            if (existingIndex != -1) {
                activeStudentIndex = existingIndex
                students[existingIndex].lat = loggedLat
                students[existingIndex].lng = loggedLng
            } else {
                val customStudent = StudentState(loggedEmail, loggedName, loggedLat, loggedLng)
                students.add(0, customStudent)
                activeStudentIndex = 0
            }
        } else {
            activeStudentIndex = 0
        }

        bindViews()
        setupListeners()
        setupSpinners()
        setupWebView()
        setupAdminWebView()

        switchAccessibility.visibility = View.GONE

        if (loggedRole.equals("Admin", ignoreCase = true)) {
            findViewById<View>(R.id.roleTabBar).visibility = View.GONE
            findViewById<TextView>(R.id.tvAppName).text = "🛡️ SafePath Admin"
            selectTab(true)
        } else {
            findViewById<View>(R.id.roleTabBar).visibility = View.GONE
            findViewById<View>(R.id.studentScroll).visibility = View.GONE
            findViewById<View>(R.id.bannerStudentIdentity).visibility = View.VISIBLE
            findViewById<TextView>(R.id.tvStudentIdentity).text = "🧑 Logged In: $loggedName ($loggedEmail)"
            switchStudent(activeStudentIndex)
            selectTab(false)
            checkPermissionsAndStartService()
        }

        startMetricsMonitoring()
        startRealtimeSync()
    }

    override fun onResume() {
        super.onResume()
        ensureSseConnected()
        lifecycleScope.launch {
            syncFromServer(fitMapOnAlertChange = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        sseSubscription?.close()
        sseSubscription = null
        moveRunnable?.let { mainHandler.removeCallbacks(it) }
        moveAllRunnable?.let { mainHandler.removeCallbacks(it) }
    }

    private fun bindViews() {
        tabStudentPanel = findViewById(R.id.tabStudentPanel)
        tabAdminPanel = findViewById(R.id.tabAdminPanel)
        layoutStudentPanel = findViewById(R.id.layoutStudentPanel)
        layoutAdminPanel = findViewById(R.id.layoutAdminPanel)

        mapWebView = findViewById(R.id.mapWebView)
        adminMapWebView = findViewById(R.id.adminMapWebView)

        tvSafetyBadge = findViewById(R.id.tvSafetyBadge)
        tvNetworkState = findViewById(R.id.tvNetworkState)
        tvGpsAccuracy = findViewById(R.id.tvGpsAccuracy)
        tvLatency = findViewById(R.id.tvLatency)
        tvBattery = findViewById(R.id.tvBattery)
        layoutEmergencyBanner = findViewById(R.id.layoutEmergencyBanner)
        tvEmergencyTitle = findViewById(R.id.tvEmergencyTitle)
        tvEmergencyDirectives = findViewById(R.id.tvEmergencyDirectives)
        tvSafeRouteInfo = findViewById(R.id.tvSafeRouteInfo)
        switchAccessibility = findViewById(R.id.switchAccessibility)
        btnMoveToSafeZone = findViewById(R.id.btnMoveToSafeZone)
        btnMoveAllToSafeZone = findViewById(R.id.btnMoveAllToSafeZone)
        bottomControlCard = findViewById(R.id.bottomControlCard)

        // Google Maps Turn-by-Turn Navigation HUD bindings
        gmapsNavOverlay = findViewById(R.id.gmapsNavOverlay)
        tvNavOverlayArrow = findViewById(R.id.tvNavOverlayArrow)
        tvNavOverlayDestName = findViewById(R.id.tvNavOverlayDestName)
        tvNavOverlayThen = findViewById(R.id.tvNavOverlayThen)
        btnNavCompass = findViewById(R.id.btnNavCompass)
        btnNavSearch = findViewById(R.id.btnNavSearch)
        btnNavSpeaker = findViewById(R.id.btnNavSpeaker)
        btnNavRoutes = findViewById(R.id.btnNavRoutes)
        tvNavDockEta = findViewById(R.id.tvNavDockEta)
        tvNavDockDistClock = findViewById(R.id.tvNavDockDistClock)
        btnNavDockSparkle = findViewById(R.id.btnNavDockSparkle)
        btnNavDockExit = findViewById(R.id.btnNavDockExit)

        chipDaniel = findViewById(R.id.chipDaniel)
        chipJohan = findViewById(R.id.chipJohan)
        chipJie = findViewById(R.id.chipJie)
        chipYuCheng = findViewById(R.id.chipYuCheng)
        chipSiling = findViewById(R.id.chipSiling)

        btnScenarioChem = findViewById(R.id.btnScenarioChem)
        btnScenarioWildfire = findViewById(R.id.btnScenarioWildfire)
        btnScenarioQuake = findViewById(R.id.btnScenarioQuake)
        btnScenarioFlood = findViewById(R.id.btnScenarioFlood)
        tvAdminCenterGps = findViewById(R.id.tvAdminCenterGps)
        cardAdminActiveAlerts = findViewById(R.id.cardAdminActiveAlerts)
        tvAdminActiveAlertsHeader = findViewById(R.id.tvAdminActiveAlertsHeader)
        tvAdminActiveAlertsDetails = findViewById(R.id.tvAdminActiveAlertsDetails)
        spinnerAdminCategory = findViewById(R.id.spinnerAdminCategory)
        spinnerAdminSeverity = findViewById(R.id.spinnerAdminSeverity)
        tvAdminRadiusLabel = findViewById(R.id.tvAdminRadiusLabel)
        seekBarAdminRadius = findViewById(R.id.seekBarAdminRadius)
        etAdminInstructions = findViewById(R.id.etAdminInstructions)
        btnAdminBroadcast = findViewById(R.id.btnAdminBroadcast)
        btnAdminClear = findViewById(R.id.btnAdminClear)
        btnAdminResetFleet = findViewById(R.id.btnAdminResetFleet)

        tvAdminFleetTitle = findViewById(R.id.tvAdminFleetTitle)
        layoutAdminFleetContainer = findViewById(R.id.layoutAdminFleetContainer)
    }

    private fun setupSpinners() {
        val catAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, alertCategoryList)
        spinnerAdminCategory.adapter = catAdapter

        val sevAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, severityLevels)
        spinnerAdminSeverity.adapter = sevAdapter
    }

    private fun setupListeners() {
        findViewById<Button>(R.id.btnSignOut).setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }

        findViewById<TextView>(R.id.tvGmapsToggleItinerary).setOnClickListener {
            val steps = findViewById<TextView>(R.id.tvGmapsItinerarySteps)
            if (steps.visibility == View.VISIBLE) {
                steps.visibility = View.GONE
                (it as TextView).text = "▼ Show Turn-by-Turn Guidance"
            } else {
                steps.visibility = View.VISIBLE
                (it as TextView).text = "▲ Hide Turn-by-Turn Guidance"
            }
        }

        tabStudentPanel.setOnClickListener { selectTab(false) }
        tabAdminPanel.setOnClickListener { selectTab(true) }

        chipDaniel.setOnClickListener { switchStudent(0) }
        chipJohan.setOnClickListener { switchStudent(1) }
        chipJie.setOnClickListener { switchStudent(2) }
        chipYuCheng.setOnClickListener { switchStudent(3) }
        chipSiling.setOnClickListener { switchStudent(4) }

        btnMoveToSafeZone.setOnClickListener {
            toggleMoveActiveStudentToSafeZone()
        }

        btnMoveAllToSafeZone.setOnClickListener {
            toggleMoveAllToSafeZones()
        }

        // Google Maps Turn-by-Turn Navigation HUD listeners
        btnNavDockExit.setOnClickListener {
            stopActiveNavigation()
        }
        btnNavCompass.setOnClickListener {
            val st = students[activeStudentIndex]
            if (::mapWebView.isInitialized && isMapLoaded) {
                mapWebView.evaluateJavascript("centerMap(${st.lat}, ${st.lng}, 17);", null)
            }
        }
        btnNavSearch.setOnClickListener {
            Toast.makeText(this, "Navigating toward: ${tvNavOverlayDestName.text}", Toast.LENGTH_SHORT).show()
        }
        btnNavSpeaker.setOnClickListener {
            Toast.makeText(this, "Voice Guidance: Follow the blue navigation arrow toward the safe haven", Toast.LENGTH_SHORT).show()
        }
        btnNavRoutes.setOnClickListener {
            val st = students[activeStudentIndex]
            if (::mapWebView.isInitialized && isMapLoaded) {
                mapWebView.evaluateJavascript("centerMap(${st.lat}, ${st.lng}, 15);", null)
            }
        }
        btnNavDockSparkle.setOnClickListener {
            Toast.makeText(this, "SafePath Assistant: Pedestrian path clear away from hazard zone", Toast.LENGTH_SHORT).show()
        }

        switchAccessibility.setOnCheckedChangeListener { _, isChecked ->
            evaluateHazardAndCalculateRoute(isChecked)
        }

        seekBarAdminRadius.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                adminRadius = progress.toDouble()
                tvAdminRadiusLabel.text = "GEOFENCE RADIUS: $progress METERS"
                if (isAdminMapLoaded && fromUser) {
                    adminMapWebView.evaluateJavascript("updateRadius($progress);", null)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnScenarioChem.setOnClickListener {
            loadScenario("Hazardous Materials", 33.8800, -117.8860, 180, "Toxic chemical vapor plume reported. Evacuate UPWIND immediately toward North Quad.")
        }
        btnScenarioWildfire.setOnClickListener {
            loadScenario("Wildfire", 33.8875, -117.8845, 200, "Approaching brush fire. Evacuate downwind away from dry vegetation.")
        }
        btnScenarioQuake.setOnClickListener {
            loadScenario("Earthquake", 33.8813, -117.8854, 200, "DROP, COVER, AND HOLD ON. Evacuate compromised buildings to open quads.")
        }
        btnScenarioFlood.setOnClickListener {
            loadScenario("Flash Flood", 33.8845, -117.8890, 180, "Flash flooding across campus lowlands. Move to high-ground assembly havens.")
        }

        btnAdminBroadcast.setOnClickListener {
            broadcastAdminAlert()
        }

        btnAdminClear.setOnClickListener {
            clearAdminAlerts()
        }

        btnAdminResetFleet.setOnClickListener {
            resetAdminFleet()
        }
    }

    private fun selectTab(isAdmin: Boolean) {
        if (isAdmin) {
            tabAdminPanel.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#DC2626")))
            tabAdminPanel.setTextColor(Color.WHITE)
            tabStudentPanel.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#E2E8F0")))
            tabStudentPanel.setTextColor(Color.parseColor("#475569"))

            layoutStudentPanel.visibility = View.GONE
            layoutAdminPanel.visibility = View.VISIBLE
            updateAdminActiveAlertsCard()
            updateAdminFleetDisplay()
            if (isAdminMapLoaded) {
                adminMapWebView.evaluateJavascript("if (typeof map !== 'undefined') map.invalidateSize();", null)
                refreshAdminMapDisplay(fitView = activeAlerts.isNotEmpty())
            }
        } else {
            tabStudentPanel.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#2563EB")))
            tabStudentPanel.setTextColor(Color.WHITE)
            tabAdminPanel.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#E2E8F0")))
            tabAdminPanel.setTextColor(Color.parseColor("#475569"))

            layoutAdminPanel.visibility = View.GONE
            layoutStudentPanel.visibility = View.VISIBLE
            refreshMapDisplay()
        }
    }

    private fun loadScenario(typeName: String, lat: Double, lng: Double, radius: Int, instructions: String) {
        adminLat = lat
        adminLng = lng
        adminRadius = radius.toDouble()

        tvAdminCenterGps.text = "📍 Center: ${String.format("%.4f, %.4f", lat, lng)}"
        tvAdminRadiusLabel.text = "GEOFENCE RADIUS: $radius METERS"
        seekBarAdminRadius.progress = radius.coerceIn(50, 800)
        etAdminInstructions.setText(instructions)

        val idx = alertCategoryList.indexOfFirst { it.contains(typeName, ignoreCase = true) }
        if (idx != -1) {
            spinnerAdminCategory.setSelection(idx)
        }

        if (isAdminMapLoaded) {
            adminMapWebView.evaluateJavascript("setEpicenter($lat, $lng, $radius);", null)
        }
    }

    private fun syncAdminControlsToAlert(alert: EmergencyAlert) {
        isSyncingAdminControls = true
        try {
            adminLat = alert.latitude
            adminLng = alert.longitude
            val clampedRadius = alert.radiusMeters.toInt().coerceIn(50, 800)
            adminRadius = alert.radiusMeters

            tvAdminCenterGps.text = "📍 Center: ${String.format("%.4f, %.4f", alert.latitude, alert.longitude)}"
            tvAdminRadiusLabel.text = "GEOFENCE RADIUS: ${alert.radiusMeters.toInt()} METERS"
            seekBarAdminRadius.progress = clampedRadius
            etAdminInstructions.setText(alert.instructions)

            val idx = alertCategoryList.indexOfFirst {
                it.contains(alert.type.serverId, ignoreCase = true) ||
                    it.contains(alert.type.displayName, ignoreCase = true)
            }
            if (idx in alertCategoryList.indices) {
                spinnerAdminCategory.setSelection(idx)
            }

            val sevIdx = severityLevels.indexOfFirst { it.equals(alert.severity.name, ignoreCase = true) }
            if (sevIdx in severityLevels.indices) {
                spinnerAdminSeverity.setSelection(sevIdx)
            }
        } finally {
            isSyncingAdminControls = false
        }
    }

    private fun updateAdminActiveAlertsCard() {
        if (!::cardAdminActiveAlerts.isInitialized) return
        if (activeAlerts.isEmpty()) {
            cardAdminActiveAlerts.visibility = View.GONE
            return
        }
        cardAdminActiveAlerts.visibility = View.VISIBLE
        tvAdminActiveAlertsHeader.text = "🚨 ACTIVE DISPATCHED ALERTS (${activeAlerts.size})"
        val summary = activeAlerts.joinToString("\n\n") { alert ->
            val affectedCount = students.count { st ->
                val d = FloatArray(1)
                android.location.Location.distanceBetween(st.lat, st.lng, alert.latitude, alert.longitude, d)
                d[0] <= alert.radiusMeters
            }
            "${alert.type.icon} ${alert.title}\n" +
                "Radius: ${alert.radiusMeters.toInt()}m · Center: ${String.format("%.4f, %.4f", alert.latitude, alert.longitude)} · $affectedCount in hazard\n" +
                alert.instructions
        }
        tvAdminActiveAlertsDetails.text = summary
    }

    private fun broadcastAdminAlert() {
        val selectedStr = alertCategoryList[spinnerAdminCategory.selectedItemPosition]
        val cleanName = selectedStr.substring(selectedStr.indexOf(' ') + 1)
        val alertType = AlertType.fromString(cleanName)
        val severityStr = severityLevels[spinnerAdminSeverity.selectedItemPosition]
        val severity = AlertSeverity.valueOf(severityStr)
        val instructions = etAdminInstructions.text.toString().ifBlank {
            "Emergency hazard reported in this sector. Evacuate to nearest safe haven immediately."
        }

        val alert = EmergencyAlert(
            id = "alert-${System.currentTimeMillis()}",
            type = alertType,
            severity = severity,
            title = "${alertType.icon} ${alertType.displayName}",
            instructions = instructions,
            latitude = adminLat,
            longitude = adminLng,
            radiusMeters = adminRadius,
            recommendedSafeZoneId = "SZ1",
            active = true
        )

        lifecycleScope.launch {
            val success = apiClient.broadcastAdminAlert(alert)
            if (success) {
                syncFromServer(fitMapOnAlertChange = true)
                Toast.makeText(this@MainActivity, "🚨 Emergency Broadcast Dispatched!", Toast.LENGTH_SHORT).show()
            } else {
                applyIncomingAlerts(listOf(alert), fitMapOnAlertChange = true)
                Toast.makeText(this@MainActivity, "⚠️ Offline mode: Alert shown locally.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun clearAdminAlerts() {
        lifecycleScope.launch {
            val success = apiClient.clearAllAlerts()
            withContext(Dispatchers.Main) {
                activeAlerts.clear()
                lastAdminFitAlertSignature = null
                students.forEach {
                    it.inHazard = false
                    it.proximityWarning = false
                    it.serverStatus = "NORMAL"
                    it.targetHaven = ""
                }
                evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
                updateAdminActiveAlertsCard()
                refreshAdminMapDisplay(fitView = false)
                val msg = if (success) "✅ All alerts cleared. Campus is safe!" else "⚠️ Cleared locally (server unreachable)."
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun resetAdminFleet() {
        val initialCoords = listOf(
            Pair(33.8813, -117.8854),
            Pair(33.8802, -117.8858),
            Pair(33.8829, -117.8828),
            Pair(33.8820, -117.8885),
            Pair(33.8835, -117.8870)
        )
        students.forEachIndexed { i, st ->
            if (i < initialCoords.size) {
                st.lat = initialCoords[i].first
                st.lng = initialCoords[i].second
                st.inHazard = false
                st.proximityWarning = false
                st.serverStatus = "NORMAL"
            }
        }

        lifecycleScope.launch {
            apiClient.resetFleetLocations()
            syncFromServer(fitMapOnAlertChange = false)
            withContext(Dispatchers.Main) {
                Toast.makeText(this@MainActivity, "✅ Student fleet reset to initial building locations", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateAdminFleetDisplay() {
        if (!::layoutAdminFleetContainer.isInitialized) return
        tvAdminFleetTitle.text = "👥 CONNECTED STUDENT FLEET (${students.size})"
        layoutAdminFleetContainer.removeAllViews()

        val density = resources.displayMetrics.density
        val padV = (7 * density).toInt()
        val dividerHeight = max(1, (0.5f * density).roundToInt())

        students.forEachIndexed { index, st ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, padV, 0, padV)
            }

            val tvName = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = "🧑 ${st.name}"
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val tvStatus = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)

                if (activeAlerts.isNotEmpty()) {
                    when {
                        st.inHazard -> {
                            text = "🚨 IN HAZARD (${st.distanceMeters}m | ~${st.estMinutes}m)"
                            setTextColor(Color.parseColor("#DC2626"))
                        }
                        st.proximityWarning -> {
                            text = "⚠️ PROXIMITY WARNING"
                            setTextColor(Color.parseColor("#D97706"))
                        }
                        else -> {
                            text = "🟢 Safe (Outside Hazard)"
                            setTextColor(Color.parseColor("#16A34A"))
                        }
                    }
                } else {
                    text = "🟢 Safe (Normal)"
                    setTextColor(Color.parseColor("#16A34A"))
                }
            }

            row.addView(tvName)
            row.addView(tvStatus)
            layoutAdminFleetContainer.addView(row)

            if (index < students.lastIndex) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dividerHeight)
                    setBackgroundColor(Color.parseColor("#E2E8F0"))
                }
                layoutAdminFleetContainer.addView(divider)
            }
        }

        if (isAdminMapLoaded) {
            refreshAdminMapDisplay(fitView = false)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        mapWebView.setBackgroundColor(Color.WHITE)
        mapWebView.settings.javaScriptEnabled = true
        mapWebView.settings.domStorageEnabled = true
        mapWebView.settings.allowFileAccess = true
        mapWebView.settings.allowContentAccess = true
        mapWebView.settings.allowFileAccessFromFileURLs = true
        mapWebView.settings.allowUniversalAccessFromFileURLs = true
        mapWebView.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

        mapWebView.addJavascriptInterface(WebAppBridge(), "AndroidApp")

        mapWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                isMapLoaded = true
                refreshMapDisplay()
                val active = students[activeStudentIndex]
                mapWebView.evaluateJavascript("centerMap(${active.lat}, ${active.lng}, 16);", null)
            }
        }

        mapWebView.loadUrl("file:///android_asset/map.html")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupAdminWebView() {
        adminMapWebView.setBackgroundColor(Color.WHITE)
        adminMapWebView.settings.javaScriptEnabled = true
        adminMapWebView.settings.domStorageEnabled = true
        adminMapWebView.settings.allowFileAccess = true
        adminMapWebView.settings.allowContentAccess = true
        adminMapWebView.settings.allowFileAccessFromFileURLs = true
        adminMapWebView.settings.allowUniversalAccessFromFileURLs = true
        adminMapWebView.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

        adminMapWebView.addJavascriptInterface(AdminWebAppBridge(), "AdminAndroidApp")

        adminMapWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                isAdminMapLoaded = true
                refreshAdminMapDisplay(fitView = activeAlerts.isNotEmpty())
            }
        }

        adminMapWebView.loadUrl("file:///android_asset/admin_map.html")
    }

    inner class WebAppBridge {
        @JavascriptInterface
        fun onMapClicked(lat: Double, lng: Double) {
            runOnUiThread {
                val st = students[activeStudentIndex]
                st.lat = lat
                st.lng = lng
                evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
                syncLocationToServer(st)
                refreshMapDisplay()
                Toast.makeText(this@MainActivity, "📍 Position moved: ${String.format("%.4f, %.4f", lat, lng)}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    inner class AdminWebAppBridge {
        @JavascriptInterface
        fun onMapClicked(lat: Double, lng: Double) {
            runOnUiThread {
                adminLat = lat
                adminLng = lng
                tvAdminCenterGps.text = "📍 Center: ${String.format("%.4f, %.4f", lat, lng)}"
                Toast.makeText(this@MainActivity, "🎯 Epicenter pinned: ${String.format("%.4f, %.4f", lat, lng)}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun switchStudent(index: Int) {
        if (index !in students.indices) return
        activeStudentIndex = index

        val chips = listOf(chipDaniel, chipJohan, chipJie, chipYuCheng, chipSiling)
        chips.forEachIndexed { i, chip ->
            if (i == index) {
                chip.setTextColor(Color.WHITE)
                androidx.core.view.ViewCompat.setBackgroundTintList(chip, ColorStateList.valueOf(Color.parseColor("#2563EB")))
            } else {
                chip.setTextColor(Color.parseColor("#475569"))
                androidx.core.view.ViewCompat.setBackgroundTintList(chip, ColorStateList.valueOf(Color.WHITE))
            }
        }

        val st = students[activeStudentIndex]
        evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
        syncLocationToServer(st)
        refreshMapDisplay()

        if (::mapWebView.isInitialized && isMapLoaded) {
            mapWebView.evaluateJavascript("centerMap(${st.lat}, ${st.lng}, 16);", null)
        }
    }

    private fun refreshMapDisplay() {
        if (!isMapLoaded || students.isEmpty() || activeStudentIndex !in students.indices) return

        val active = students[activeStudentIndex]
        val safeActiveName = gson.toJson(active.name)
        mapWebView.evaluateJavascript("updateUser($safeActiveName, ${active.lat}, ${active.lng}, ${active.inHazard});", null)

        // When logged in as student, only see their own name and location!
        if (loggedRole.equals("Admin", ignoreCase = true)) {
            val others = students.filterIndexed { i, _ -> i != activeStudentIndex }.map {
                mapOf("email" to it.email, "name" to it.name, "lat" to it.lat, "lng" to it.lng, "inHazard" to it.inHazard)
            }
            val othersJson = gson.toJson(others)
            mapWebView.evaluateJavascript("setOtherStudents($othersJson);", null)
        } else {
            // Student role: Never show other students on the personal student map!
            mapWebView.evaluateJavascript("setOtherStudents([]);", null)
        }

        if (activeAlerts.isNotEmpty()) {
            val alertsPayload = activeAlerts.map {
                mapOf(
                    "latitude" to it.latitude,
                    "longitude" to it.longitude,
                    "radiusMeters" to it.radiusMeters,
                    "title" to it.title
                )
            }
            mapWebView.evaluateJavascript("setHazards(${gson.toJson(alertsPayload)});", null)
        } else {
            mapWebView.evaluateJavascript("clearHazard();", null)
        }
    }

    private fun alertSignature(alerts: List<EmergencyAlert>): String {
        return alerts.joinToString("|") {
            "${it.id}:${it.type.name}:${it.severity.name}:${it.title}:${it.latitude}:${it.longitude}:${it.radiusMeters}:${it.active}"
        }
    }

    private fun fleetSignature(list: List<StudentState>): String {
        return list.joinToString("|") {
            "${it.email}:${it.name}:${it.lat}:${it.lng}:${it.serverStatus}"
        }
    }

    private fun refreshAdminMapDisplay(fitView: Boolean = false) {
        if (!isAdminMapLoaded) return
        if (activeAlerts.isEmpty()) {
            adminMapWebView.evaluateJavascript("clearHazard();", null)
            adminMapWebView.evaluateJavascript("setEpicenter($adminLat, $adminLng, $adminRadius);", null)
        } else {
            val currentSig = alertSignature(activeAlerts)
            val shouldFit = fitView && (lastAdminFitAlertSignature != currentSig)
            if (shouldFit) {
                lastAdminFitAlertSignature = currentSig
            }
            val alertsPayload = activeAlerts.map {
                mapOf(
                    "latitude" to it.latitude,
                    "longitude" to it.longitude,
                    "radiusMeters" to it.radiusMeters,
                    "title" to it.title
                )
            }
            adminMapWebView.evaluateJavascript("clearEpicenterPin();", null)
            adminMapWebView.evaluateJavascript("setHazards(${gson.toJson(alertsPayload)}, $shouldFit);", null)
        }

        val fleet = students.map {
            mapOf(
                "email" to it.email,
                "name" to it.name,
                "lat" to it.lat,
                "lng" to it.lng,
                "inHazard" to it.inHazard,
                "proximityWarning" to it.proximityWarning
            )
        }
        adminMapWebView.evaluateJavascript("setFleetStudents(${gson.toJson(fleet)});", null)
    }

    private fun evaluateHazardAndCalculateRoute(isAccessible: Boolean) {
        val activeAlert = activeAlerts.firstOrNull()

        students.forEach { st ->
            var inHazard = false
            var proximityWarn = false
            for (alert in activeAlerts) {
                if (!alert.active) continue
                val dist = FloatArray(1)
                android.location.Location.distanceBetween(
                    st.lat, st.lng,
                    alert.latitude, alert.longitude,
                    dist
                )
                if (dist[0] <= alert.radiusMeters) {
                    inHazard = true
                    break
                } else if (dist[0] <= alert.radiusMeters + 120f) {
                    proximityWarn = true
                }
            }
            st.inHazard = inHazard
            st.proximityWarning = !inHazard && proximityWarn

            val route = pathfinder.generateSafeRoute(st.lat, st.lng, activeAlerts, isAccessible)
            if (route != null) {
                st.distanceMeters = route.totalDistanceMeters.toInt()
                st.estMinutes = route.estimatedTimeMinutes
                if (st.inHazard || st.targetHaven.isEmpty()) {
                    st.targetHaven = route.destinationSafeZone.name
                }
            } else {
                st.distanceMeters = 0
                st.estMinutes = 0
                if (st.targetHaven.isEmpty()) {
                    st.targetHaven = "Safe Zone"
                }
            }
        }

        val active = students.getOrNull(activeStudentIndex)

        // Google Maps HUD Views
        findViewById<View?>(R.id.barGmapsManeuver)
        findViewById<TextView?>(R.id.tvGmapsManeuverIcon)
        findViewById<TextView?>(R.id.tvGmapsPrimaryInstruction)
        findViewById<TextView?>(R.id.tvGmapsSecondaryInstruction)
        findViewById<TextView?>(R.id.tvGmapsStatusPill)
        findViewById<TextView?>(R.id.tvGmapsEta)
        findViewById<TextView?>(R.id.tvGmapsDistance)
        findViewById<TextView?>(R.id.tvGmapsHavenName)
        findViewById<TextView?>(R.id.tvGmapsItinerarySteps)

        layoutEmergencyBanner.visibility = View.GONE
        findViewById<View?>(R.id.cardGmapsNavigation)?.visibility = View.GONE
        tvSafeRouteInfo.visibility = View.GONE
        btnMoveAllToSafeZone.visibility = View.GONE

        if (loggedRole.equals("Admin", ignoreCase = true)) {
            if (activeAlerts.isNotEmpty()) {
                tvSafetyBadge.text = "🚨 ${activeAlerts.size} ACTIVE"
                tvSafetyBadge.setTextColor(Color.parseColor("#DC2626"))
                tvSafetyBadge.setBackgroundResource(R.drawable.badge_hazard)
            } else {
                tvSafetyBadge.text = "ALL CLEAR"
                tvSafetyBadge.setTextColor(Color.parseColor("#16A34A"))
                tvSafetyBadge.setBackgroundResource(R.drawable.badge_safe)
            }
            bottomControlCard.visibility = View.GONE
            btnMoveToSafeZone.visibility = View.GONE
        } else if (active != null && active.inHazard && activeAlert != null) {
            tvSafetyBadge.text = "🚨 IN HAZARD"
            tvSafetyBadge.setTextColor(Color.parseColor("#DC2626"))
            tvSafetyBadge.setBackgroundResource(R.drawable.badge_hazard)
            bottomControlCard.visibility = View.VISIBLE
            btnMoveToSafeZone.visibility = View.VISIBLE

            val route = pathfinder.generateSafeRoute(active.lat, active.lng, activeAlerts, isAccessible)
            if (route != null) {
                val points = mutableListOf(listOf(active.lat, active.lng))
                route.waypoints.forEach { points.add(listOf(it.latitude, it.longitude)) }
                points.add(listOf(route.destinationSafeZone.latitude, route.destinationSafeZone.longitude))

                val coordsJson = gson.toJson(points)
                if (::mapWebView.isInitialized && isMapLoaded) {
                    mapWebView.evaluateJavascript("setSafeRoute($coordsJson);", null)
                }

                btnMoveToSafeZone.text = if (moveRunnable != null) "⏹️ Stop Moving" else "🏃 Move to Safe Zone"
            }
        } else {
            tvSafetyBadge.text = "SAFE"
            tvSafetyBadge.setTextColor(Color.parseColor("#16A34A"))
            tvSafetyBadge.setBackgroundResource(R.drawable.badge_safe)
            bottomControlCard.visibility = View.GONE
            btnMoveToSafeZone.visibility = View.GONE

            if (::mapWebView.isInitialized && isMapLoaded) {
                mapWebView.evaluateJavascript("clearSafeRoute();", null)
            }
        }

        refreshMapDisplay()
        updateAdminActiveAlertsCard()
        updateAdminFleetDisplay()
    }

    private fun calculateBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaLambda = Math.toRadians(lon2 - lon1)
        val y = Math.sin(deltaLambda) * Math.cos(phi2)
        val x = Math.cos(phi1) * Math.sin(phi2) - Math.sin(phi1) * Math.cos(phi2) * Math.cos(deltaLambda)
        val bearing = Math.toDegrees(Math.atan2(y, x)).toFloat()
        return (bearing + 360f) % 360f
    }

    private fun stopActiveNavigation() {
        if (moveRunnable != null) {
            mainHandler.removeCallbacks(moveRunnable!!)
            moveRunnable = null
        }
        btnMoveToSafeZone.text = "🏃 Move to Safe Zone"
        gmapsNavOverlay.visibility = View.GONE
        if (::mapWebView.isInitialized && isMapLoaded) {
            mapWebView.evaluateJavascript("stopNavPuck();", null)
        }
        refreshMapDisplay()
    }

    private fun toggleMoveActiveStudentToSafeZone() {
        if (moveRunnable != null) {
            stopActiveNavigation()
            return
        }

        val st = students[activeStudentIndex]
        if (!st.inHazard) {
            Toast.makeText(this, "You are outside the affected hazard area. No evacuation required.", Toast.LENGTH_SHORT).show()
            return
        }

        val route = pathfinder.generateSafeRoute(st.lat, st.lng, activeAlerts, switchAccessibility.isChecked)
        if (route == null) {
            Toast.makeText(this, "You are already in a safe zone!", Toast.LENGTH_SHORT).show()
            return
        }
        st.targetHaven = route.destinationSafeZone.name

        val points = mutableListOf(Pair(st.lat, st.lng))
        route.waypoints.forEach { points.add(Pair(it.latitude, it.longitude)) }
        points.add(Pair(route.destinationSafeZone.latitude, route.destinationSafeZone.longitude))

        val fineSteps = mutableListOf<Pair<Double, Double>>()
        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            val dist = FloatArray(1)
            android.location.Location.distanceBetween(p1.first, p1.second, p2.first, p2.second, dist)
            val steps = max(1, (dist[0] / 18f).roundToInt())
            for (s in 1..steps) {
                val frac = s.toDouble() / steps.toDouble()
                fineSteps.add(Pair(p1.first + (p2.first - p1.first) * frac, p1.second + (p2.second - p1.second) * frac))
            }
        }

        var stepIdx = 0
        btnMoveToSafeZone.text = "⏹️ Stop Moving"

        // Activate Google Maps Navigation HUD overlay matching media_1790888545376.png
        gmapsNavOverlay.visibility = View.VISIBLE
        tvNavOverlayDestName.text = route.destinationSafeZone.name
        tvNavOverlayThen.text = "Then ↰ Safe Assembly Corridor"
        tvNavDockEta.text = "${route.estimatedTimeMinutes} min"
        val clockArrival = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() + route.estimatedTimeMinutes * 60 * 1000L))
        tvNavDockDistClock.text = "${route.totalDistanceMeters.toInt()} m · $clockArrival"

        val initialBearing = if (fineSteps.isNotEmpty()) {
            calculateBearing(st.lat, st.lng, fineSteps[0].first, fineSteps[0].second)
        } else 0f
        if (::mapWebView.isInitialized && isMapLoaded) {
            mapWebView.evaluateJavascript("setNavPuck(${st.lat}, ${st.lng}, $initialBearing);", null)
        }

        moveRunnable = object : Runnable {
            override fun run() {
                if (stepIdx < fineSteps.size) {
                    val pt = fineSteps[stepIdx]
                    val bearing = if (stepIdx + 1 < fineSteps.size) {
                        calculateBearing(pt.first, pt.second, fineSteps[stepIdx + 1].first, fineSteps[stepIdx + 1].second)
                    } else 0f

                    st.lat = pt.first
                    st.lng = pt.second
                    stepIdx++

                    var remainingMeters = 0.0
                    for (k in stepIdx until fineSteps.size - 1) {
                        val d = FloatArray(1)
                        android.location.Location.distanceBetween(
                            fineSteps[k].first, fineSteps[k].second,
                            fineSteps[k + 1].first, fineSteps[k + 1].second, d
                        )
                        remainingMeters += d[0]
                    }

                    val walkSpeed = if (switchAccessibility.isChecked) 0.85 else 1.2
                    val remainingMins = if (remainingMeters <= 25) 0 else max(1, (remainingMeters / walkSpeed / 60.0).roundToInt())

                    st.distanceMeters = remainingMeters.toInt()
                    st.estMinutes = remainingMins

                    // Update Google Maps HUD dynamically
                    tvNavDockEta.text = "$remainingMins min"
                    val stepArrival = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() + remainingMins * 60 * 1000L))
                    tvNavDockDistClock.text = "${remainingMeters.toInt()} m · $stepArrival"

                    if (::mapWebView.isInitialized && isMapLoaded) {
                        mapWebView.evaluateJavascript("setNavPuck(${st.lat}, ${st.lng}, $bearing);", null)
                    }

                    evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
                    syncLocationToServer(st)
                    mainHandler.postDelayed(this, 600L)
                } else {
                    stopActiveNavigation()
                    st.lat = route.destinationSafeZone.latitude
                    st.lng = route.destinationSafeZone.longitude
                    st.distanceMeters = 0
                    st.estMinutes = 0
                    st.inHazard = false
                    st.targetHaven = ""
                    syncLocationToServer(st)
                    evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
                    Toast.makeText(this@MainActivity, "🎉 Safely Arrived at ${route.destinationSafeZone.name}!", Toast.LENGTH_LONG).show()
                }
            }
        }
        mainHandler.post(moveRunnable!!)
    }

    private fun toggleMoveAllToSafeZones() {
        if (moveAllRunnable != null) {
            mainHandler.removeCallbacks(moveAllRunnable!!)
            moveAllRunnable = null
            btnMoveAllToSafeZone.text = "👥 Move All"
            return
        }

        data class Plan(val student: StudentState, val steps: List<Pair<Double, Double>>, var stepIdx: Int = 0, var done: Boolean = false, val destName: String)
        val plans = mutableListOf<Plan>()

        // Check each student: ONLY MOVE STUDENTS IN THE AFFECTED HAZARD AREA!
        // "and also check if the students is not in the affected area, move all do not change the students positions that not in affected area"
        for (s in students) {
            if (!s.inHazard) {
                // DO NOT change positions of students outside the affected hazard area!
                continue
            }

            val route = pathfinder.generateSafeRoute(s.lat, s.lng, activeAlerts, switchAccessibility.isChecked)
            if (route != null) {
                s.targetHaven = route.destinationSafeZone.name
                val pts = mutableListOf(Pair(s.lat, s.lng))
                route.waypoints.forEach { pts.add(Pair(it.latitude, it.longitude)) }
                pts.add(Pair(route.destinationSafeZone.latitude, route.destinationSafeZone.longitude))

                val fine = mutableListOf<Pair<Double, Double>>()
                for (i in 0 until pts.size - 1) {
                    val p1 = pts[i]
                    val p2 = pts[i + 1]
                    val dist = FloatArray(1)
                    android.location.Location.distanceBetween(p1.first, p1.second, p2.first, p2.second, dist)
                    val count = max(1, (dist[0] / 18f).roundToInt())
                    for (c in 1..count) {
                        val f = c.toDouble() / count.toDouble()
                        fine.add(Pair(p1.first + (p2.first - p1.first) * f, p1.second + (p2.second - p1.second) * f))
                    }
                }
                plans.add(Plan(s, fine, 0, false, route.destinationSafeZone.name))
            }
        }

        if (plans.isEmpty()) {
            Toast.makeText(this, "All students are already safe outside the affected hazard area. No positions changed.", Toast.LENGTH_SHORT).show()
            return
        }

        btnMoveAllToSafeZone.text = "⏹️ Stop All"

        moveAllRunnable = object : Runnable {
            override fun run() {
                var anyActive = false
                for (plan in plans) {
                    if (plan.done) continue
                    if (plan.stepIdx < plan.steps.size) {
                        anyActive = true
                        val pt = plan.steps[plan.stepIdx]
                        plan.student.lat = pt.first
                        plan.student.lng = pt.second
                        plan.student.targetHaven = plan.destName
                        plan.stepIdx++

                        var rem = 0.0
                        for (k in plan.stepIdx until plan.steps.size - 1) {
                            val d = FloatArray(1)
                            android.location.Location.distanceBetween(
                                plan.steps[k].first, plan.steps[k].second,
                                plan.steps[k + 1].first, plan.steps[k + 1].second, d
                            )
                            rem += d[0]
                        }
                        val mins = if (rem <= 25) 0 else max(1, (rem / 1.2 / 60.0).roundToInt())
                        plan.student.distanceMeters = rem.toInt()
                        plan.student.estMinutes = mins
                        syncLocationToServer(plan.student)
                    } else {
                        plan.done = true
                        if (plan.steps.isNotEmpty()) {
                            plan.student.lat = plan.steps.last().first
                            plan.student.lng = plan.steps.last().second
                        }
                        plan.student.distanceMeters = 0
                        plan.student.estMinutes = 0
                        plan.student.inHazard = false
                        plan.student.targetHaven = ""
                        syncLocationToServer(plan.student)
                    }
                }

                evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
                refreshMapDisplay()

                if (anyActive) {
                    mainHandler.postDelayed(this, 600L)
                } else {
                    mainHandler.removeCallbacks(this)
                    moveAllRunnable = null
                    btnMoveAllToSafeZone.text = "👥 Move All"
                    Toast.makeText(this@MainActivity, "🎉 All Students In Hazard Area Safely Evacuated to Safe Havens!", Toast.LENGTH_LONG).show()
                }
            }
        }
        mainHandler.post(moveAllRunnable!!)
    }

    private fun syncLocationToServer(st: StudentState) {
        lifecycleScope.launch(Dispatchers.IO) {
            val net = metricsManager.detectNetworkStatus()
            val battery = metricsManager.getBatteryLevel()
            apiClient.updateLocation(
                UserLocation(
                    email = st.email,
                    latitude = st.lat,
                    longitude = st.lng,
                    accuracyMeters = 3.5f,
                    networkStatus = net,
                    batteryPercent = battery
                ),
                distanceMeters = st.distanceMeters,
                estMinutes = st.estMinutes,
                targetHaven = if (st.targetHaven.isNotEmpty()) st.targetHaven else null
            )
        }
    }

    private fun startRealtimeSync() {
        ensureSseConnected()
        lifecycleScope.launch(Dispatchers.IO) {
            while (true) {
                syncFromServer(fitMapOnAlertChange = true)
                kotlinx.coroutines.delay(4000L)
            }
        }
    }

    private fun ensureSseConnected() {
        val current = sseSubscription
        if (current != null && !current.cancelled) return

        sseSubscription = apiClient.subscribeEvents(lifecycleScope, object : SafePathApiClient.SseListener {
            override fun onInit(activeAlerts: List<EmergencyAlert>, serverTime: Long) {
                runOnUiThread {
                    applyIncomingAlerts(activeAlerts, fitMapOnAlertChange = true)
                    lifecycleScope.launch { syncFleetOnly() }
                }
            }

            override fun onAlertBroadcast(alert: EmergencyAlert, serverTimestamp: Long) {
                runOnUiThread {
                    val updated = activeAlerts.filterNot { it.id == alert.id }.toMutableList()
                    updated.add(0, alert)
                    applyIncomingAlerts(updated, fitMapOnAlertChange = true)
                    lifecycleScope.launch { syncFleetOnly() }
                }
            }

            override fun onAlertResolved(alertId: String) {
                runOnUiThread {
                    val updated = activeAlerts.filterNot { it.id == alertId }
                    applyIncomingAlerts(updated, fitMapOnAlertChange = false)
                    lifecycleScope.launch { syncFleetOnly() }
                }
            }

            override fun onAlertCleared() {
                runOnUiThread {
                    applyIncomingAlerts(emptyList(), fitMapOnAlertChange = false)
                    lifecycleScope.launch { syncFleetOnly() }
                }
            }

            override fun onUserLocationUpdate(user: SafePathApiClient.FleetUser) {
                runOnUiThread {
                    applySingleUserUpdate(user)
                }
            }

            override fun onUserDeleted(email: String) {
                runOnUiThread {
                    removeFleetUser(email)
                }
            }
        })
    }

    private suspend fun syncFleetOnly() {
        val users = apiClient.fetchFleetUsers() ?: return
        withContext(Dispatchers.Main) {
            applyIncomingFleet(users)
        }
    }

    private suspend fun syncFromServer(fitMapOnAlertChange: Boolean = true) {
        val startedAt = System.currentTimeMillis()
        val alerts = apiClient.fetchActiveAlerts()
        val users = apiClient.fetchFleetUsers()
        val rtt = maxOf(5L, System.currentTimeMillis() - startedAt)

        withContext(Dispatchers.Main) {
            if (alerts != null || users != null) {
                lastServerLatencyMs = rtt
            }
            if (alerts != null) {
                applyIncomingAlerts(alerts, fitMapOnAlertChange = fitMapOnAlertChange)
            }
            if (users != null) {
                applyIncomingFleet(users)
            }
        }
    }

    private fun applyIncomingAlerts(incomingAlerts: List<EmergencyAlert>, fitMapOnAlertChange: Boolean) {
        if (alertSignature(activeAlerts) == alertSignature(incomingAlerts)) {
            return
        }

        activeAlerts.clear()
        activeAlerts.addAll(incomingAlerts)

        if (activeAlerts.isNotEmpty()) {
            syncAdminControlsToAlert(activeAlerts[0])
        } else {
            lastAdminFitAlertSignature = null
            if (moveRunnable != null) {
                stopActiveNavigation()
            }
        }

        evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
        refreshAdminMapDisplay(fitView = fitMapOnAlertChange && activeAlerts.isNotEmpty())
    }

    private fun applyIncomingFleet(fleetUsers: List<SafePathApiClient.FleetUser>) {
        val prevSig = fleetSignature(students)
        val filtered = fleetUsers.filter {
            !it.role.equals("Admin", ignoreCase = true) &&
                !resolveCanonicalEmail(it.email).equals("admin@safepath.com", ignoreCase = true)
        }
        val activeEmail = if (!loggedRole.equals("Admin", ignoreCase = true)) loggedEmail else null

        val updated = mutableListOf<StudentState>()
        for (u in filtered) {
            val canonical = resolveCanonicalEmail(u.email)
            val existing = students.find { resolveCanonicalEmail(it.email) == canonical }
            val keepLocalPos = (moveRunnable != null && canonical == activeEmail) || (moveAllRunnable != null)
            val lat = if (keepLocalPos && existing != null) existing.lat else u.latitude
            val lng = if (keepLocalPos && existing != null) existing.lng else u.longitude

            updated.add(
                StudentState(
                    email = canonical,
                    name = u.name,
                    lat = lat,
                    lng = lng,
                    inHazard = existing?.inHazard ?: (u.status == "IN HAZARD"),
                    proximityWarning = existing?.proximityWarning ?: (u.status == "PROXIMITY WARNING"),
                    serverStatus = u.status,
                    distanceMeters = u.distanceMeters ?: existing?.distanceMeters ?: 0,
                    estMinutes = u.estMinutes ?: existing?.estMinutes ?: 0,
                    targetHaven = u.targetHaven ?: existing?.targetHaven ?: ""
                )
            )
        }

        if (activeEmail != null && updated.none { it.email == activeEmail }) {
            students.find { resolveCanonicalEmail(it.email) == activeEmail }?.let { updated.add(0, it) }
        }

        if (updated.isNotEmpty()) {
            students.clear()
            students.addAll(updated)
            if (activeEmail != null) {
                val idx = students.indexOfFirst { it.email == activeEmail }
                if (idx != -1) activeStudentIndex = idx
            } else if (activeStudentIndex !in students.indices) {
                activeStudentIndex = 0
            }
        }

        if (prevSig != fleetSignature(students)) {
            evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
        }
    }

    private fun applySingleUserUpdate(user: SafePathApiClient.FleetUser) {
        if (user.role.equals("Admin", ignoreCase = true) ||
            resolveCanonicalEmail(user.email).equals("admin@safepath.com", ignoreCase = true)
        ) {
            return
        }

        val canonical = resolveCanonicalEmail(user.email)
        val activeEmail = if (!loggedRole.equals("Admin", ignoreCase = true)) loggedEmail else null
        if (moveRunnable != null && canonical == activeEmail) return

        val existing = students.find { resolveCanonicalEmail(it.email) == canonical }
        if (existing != null) {
            existing.name = user.name
            existing.lat = user.latitude
            existing.lng = user.longitude
            existing.serverStatus = user.status
            if (user.distanceMeters != null) existing.distanceMeters = user.distanceMeters
            if (user.estMinutes != null) existing.estMinutes = user.estMinutes
            if (user.targetHaven != null) existing.targetHaven = user.targetHaven
        } else {
            students.add(
                StudentState(
                    email = canonical,
                    name = user.name,
                    lat = user.latitude,
                    lng = user.longitude,
                    inHazard = user.status == "IN HAZARD",
                    proximityWarning = user.status == "PROXIMITY WARNING",
                    serverStatus = user.status,
                    distanceMeters = user.distanceMeters ?: 0,
                    estMinutes = user.estMinutes ?: 0,
                    targetHaven = user.targetHaven ?: ""
                )
            )
        }

        evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
    }

    private fun removeFleetUser(rawEmail: String) {
        val canonical = resolveCanonicalEmail(rawEmail)
        val activeEmail = if (!loggedRole.equals("Admin", ignoreCase = true)) loggedEmail else null
        if (activeEmail != null && canonical == activeEmail) return

        val removed = students.removeAll { resolveCanonicalEmail(it.email) == canonical }
        if (removed) {
            if (activeEmail != null) {
                val idx = students.indexOfFirst { it.email == activeEmail }
                if (idx != -1) activeStudentIndex = idx
            } else if (activeStudentIndex !in students.indices) {
                activeStudentIndex = 0
            }
            evaluateHazardAndCalculateRoute(switchAccessibility.isChecked)
        }
    }

    private fun startMetricsMonitoring() {
        lifecycleScope.launch {
            while (true) {
                val net = metricsManager.detectNetworkStatus()
                tvNetworkState.text = when (net) {
                    NetworkStatus.WIFI -> "📶 WiFi"
                    NetworkStatus.CELLULAR_4G -> "📡 4G/5G"
                    NetworkStatus.WEAK_CELLULAR -> "📶 2G/3G Weak"
                    NetworkStatus.OFFLINE -> "🚫 Offline"
                }
                tvGpsAccuracy.text = "🎯 ±3.5m"
                tvLatency.text = "⚡ ${lastServerLatencyMs}ms"
                tvBattery.text = "🔋 ${metricsManager.getBatteryLevel()}%"
                kotlinx.coroutines.delay(2000L)
            }
        }
    }

    private fun checkPermissionsAndStartService() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startLocationService()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            )
        }
    }

    private fun startLocationService() {
        val intent = Intent(this, LocationTrackingService::class.java).apply {
            putExtra("extra_user_email", loggedEmail)
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun initCampusData() {
        safeZones.add(SafeZone("SZ1", "North Quad Assembly Field", "assembly", 33.8842, -117.8855, 1500, listOf("Medical", "Water"), true, "Open quad"))
        safeZones.add(SafeZone("SZ2", "East Campus Safe Haven (West of Freeway)", "exit", 33.8830, -117.8840, 2000, listOf("Ambulance Bay", "Evacuation Shuttles"), true, "Safe haven west of CA-57"))
        safeZones.add(SafeZone("SZ3", "West Athletics Pavilion", "shelter", 33.8850, -117.8895, 1200, listOf("HEPA Filters"), true, "Shelter"))
        safeZones.add(SafeZone("SZ4", "South Gate Egress", "exit", 33.8785, -117.8850, 1000, listOf("Escort"), true, "South exit"))
        safeZones.add(SafeZone("SZ5", "North Regional Perimeter Haven", "assembly", 33.8885, -117.8855, 3000, listOf("Medical", "Water"), true, "North regional safe haven"))
        safeZones.add(SafeZone("SZ6", "West Regional Safe Center", "shelter", 33.8850, -117.8935, 3000, listOf("Shelter", "Water"), true, "West regional safe shelter"))
        safeZones.add(SafeZone("SZ7", "South Regional Safe Center", "exit", 33.8745, -117.8850, 3000, listOf("Shuttle", "Escort"), true, "South regional safe exit"))
        safeZones.add(SafeZone("SZ8", "Southwest Perimeter Assembly", "exit", 33.8770, -117.8910, 3000, listOf("Escort"), true, "Southwest perimeter assembly"))

        walkwayNodes.add(WalkwayNode("N1", 33.8813, -117.8854, "Library Plaza"))
        walkwayNodes.add(WalkwayNode("N2", 33.8800, -117.8860, "Science Concourse"))
        walkwayNodes.add(WalkwayNode("N3", 33.8805, -117.8852, "Central Spine South"))
        walkwayNodes.add(WalkwayNode("N4", 33.8820, -117.8852, "Central Spine Middle"))
        walkwayNodes.add(WalkwayNode("N5", 33.8835, -117.8853, "Central Spine North"))
        walkwayNodes.add(WalkwayNode("N6", 33.8842, -117.8855, "North Quad Lawn (SZ1)"))
        walkwayNodes.add(WalkwayNode("N7", 33.8820, -117.8870, "Student Union Walkway"))
        walkwayNodes.add(WalkwayNode("N8", 33.8820, -117.8885, "TSU Courtyard"))
        walkwayNodes.add(WalkwayNode("N9", 33.8835, -117.8870, "Health Center Promenade"))
        walkwayNodes.add(WalkwayNode("N10", 33.8850, -117.8895, "West Stadium Pavilion (SZ3)"))
        walkwayNodes.add(WalkwayNode("N11", 33.8829, -117.8840, "Engineering Access Walk"))
        walkwayNodes.add(WalkwayNode("N12", 33.8829, -117.8835, "Engineering Quad"))
        walkwayNodes.add(WalkwayNode("N13", 33.8830, -117.8840, "East Campus Safe Haven (SZ2)"))
        walkwayNodes.add(WalkwayNode("N14", 33.8808, -117.8835, "Humanities Terrace"))
        walkwayNodes.add(WalkwayNode("N15", 33.8795, -117.8840, "Police Center Lane"))
        walkwayNodes.add(WalkwayNode("N16", 33.8785, -117.8850, "South Gate Egress (SZ4)"))
        walkwayNodes.add(WalkwayNode("N17", 33.8860, -117.8850, "Housing North Connector"))
        walkwayNodes.add(WalkwayNode("N18", 33.8865, -117.8845, "Dorms Main Entrance"))
        walkwayNodes.add(WalkwayNode("N19", 33.8810, -117.8875, "Arts Walkway"))
        walkwayNodes.add(WalkwayNode("N20", 33.8798, -117.8880, "Southwest Outer Walkway"))

        walkwayEdges.add(WalkwayEdge("N1", "N3", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N1", "N4", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N1", "N7", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N2", "N3", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N2", "N19", accessible = false, hasStairs = true))
        walkwayEdges.add(WalkwayEdge("N2", "N15", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N3", "N4", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N3", "N14", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N3", "N15", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N4", "N5", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N4", "N7", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N4", "N11", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N4", "N13", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N5", "N6", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N5", "N9", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N5", "N10", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N5", "N17", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N6", "N17", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N7", "N8", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N7", "N9", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N8", "N10", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N8", "N19", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N9", "N10", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N11", "N12", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N12", "N13", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N14", "N12", accessible = false, hasStairs = true))
        walkwayEdges.add(WalkwayEdge("N14", "N13", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N15", "N16", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N17", "N18", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N19", "N20", accessible = true, hasStairs = false))
        walkwayEdges.add(WalkwayEdge("N20", "N16", accessible = true, hasStairs = false))
    }
}
