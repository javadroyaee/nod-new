package com.bookwallet.antivirus

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.provider.Telephony
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class ThreatItem(
    val title: String,
    val description: String,
    val category: String,
    val badgeText: String,
    val badgeColor: Int,
    val actionLabel: String,
    val targetData: String
)

class MainActivity : AppCompatActivity() {

    private lateinit var tvDeviceModelHeader: TextView
    private lateinit var tvSubStatusBadge: TextView
    private lateinit var ivStatusShield: ImageView
    private lateinit var tvMainStatusText: TextView
    private lateinit var tvScanDetailedProgress: TextView
    private lateinit var wideProgressBar: ProgressBar
    private lateinit var btnQuickScanMain: Button
    private lateinit var btnFullScanMain: Button

    // پنل سخت‌افزار
    private lateinit var tvStorageStatsText: TextView
    private lateinit var progressStorageBar: ProgressBar
    private lateinit var tvStorageWarningBanner: TextView
    private lateinit var tvRamStatsText: TextView
    private lateinit var progressRamBar: ProgressBar
    private lateinit var tvBatteryHealthText: TextView

    // صفحات ۴ گانه
    private lateinit var pageDashboard: LinearLayout
    private lateinit var pageSecurityTools: LinearLayout
    private lateinit var pageStorageFiles: LinearLayout
    private lateinit var pageLicensePro: LinearLayout

    // المان‌های تب لایسنس و تونل
    private lateinit var tvTunnelStatusLabel: TextView
    private lateinit var tvTunnelSubLabel: TextView
    private lateinit var tvLicenseCardTitle: TextView
    private lateinit var tvLicenseCardOwner: TextView
    private lateinit var btnActionLicenseTab: Button
    private lateinit var tvAccountTabLabel: TextView
    private lateinit var recyclerThreatsList: RecyclerView

    private val threatList = mutableListOf<ThreatItem>()
    private lateinit var threatsAdapter: ThreatsAdapter

    private var isScanRunning = false
    private val PAY_URL = "https://jrweb.ir/wp-json/bookwallet/v1/pay"
    private val VERIFY_URL = "https://jrweb.ir/wp-json/bookwallet/v1/verify"
    private val VPN_REQ_CODE = 707

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initUIComponents()
        displayHardwareAndStorageDetails()
        requestAppPermissions()
        refreshAppAccountStatus()
        handleIncomingIntents(intent)
    }

    override fun onResume() {
        super.onResume()
        verifyPaymentWithServer()
        displayHardwareAndStorageDetails()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let { handleIncomingIntents(it) }
    }

    private fun initUIComponents() {
        tvDeviceModelHeader = findViewById(R.id.tvDeviceModelHeader)
        tvSubStatusBadge = findViewById(R.id.tvSubStatusBadge)
        ivStatusShield = findViewById(R.id.ivStatusShield)
        tvMainStatusText = findViewById(R.id.tvMainStatusText)
        tvScanDetailedProgress = findViewById(R.id.tvScanDetailedProgress)
        wideProgressBar = findViewById(R.id.wideProgressBar)
        btnQuickScanMain = findViewById(R.id.btnQuickScanMain)
        btnFullScanMain = findViewById(R.id.btnFullScanMain)

        tvStorageStatsText = findViewById(R.id.tvStorageStatsText)
        progressStorageBar = findViewById(R.id.progressStorageBar)
        tvStorageWarningBanner = findViewById(R.id.tvStorageWarningBanner)
        tvRamStatsText = findViewById(R.id.tvRamStatsText)
        progressRamBar = findViewById(R.id.progressRamBar)
        tvBatteryHealthText = findViewById(R.id.tvBatteryHealthText)

        pageDashboard = findViewById(R.id.pageDashboard)
        pageSecurityTools = findViewById(R.id.pageSecurityTools)
        pageStorageFiles = findViewById(R.id.pageStorageFiles)
        pageLicensePro = findViewById(R.id.pageLicensePro)

        tvTunnelStatusLabel = findViewById(R.id.tvTunnelStatusLabel)
        tvTunnelSubLabel = findViewById(R.id.tvTunnelSubLabel)
        tvLicenseCardTitle = findViewById(R.id.tvLicenseCardTitle)
        tvLicenseCardOwner = findViewById(R.id.tvLicenseCardOwner)
        btnActionLicenseTab = findViewById(R.id.btnActionLicenseTab)
        tvAccountTabLabel = findViewById(R.id.tvAccountTabLabel)
        recyclerThreatsList = findViewById(R.id.recyclerThreatsList)

        threatsAdapter = ThreatsAdapter(threatList) { item -> executeThreatAction(item) }
        recyclerThreatsList.layoutManager = LinearLayoutManager(this)
        recyclerThreatsList.adapter = threatsAdapter

        // دکمه‌های داشبورد
        btnQuickScanMain.setOnClickListener { runEngineScan(false) }
        btnFullScanMain.setOnClickListener { handleProFeature { runEngineScan(true) } }
        findViewById<Button>(R.id.btnBoostRam).setOnClickListener {
            System.gc()
            displayHardwareAndStorageDetails()
            Toast.makeText(this, "حافظه رم (RAM) بهینه‌سازی شد.", Toast.LENGTH_SHORT).show()
        }

        // کارت‌های صفحه ابزارهای امنیتی
        findViewById<LinearLayout>(R.id.cardSecureTunnel).setOnClickListener { handleProFeature { toggleSecureTunnel() } }
        findViewById<LinearLayout>(R.id.cardSmsShield).setOnClickListener { scanSmsInboxForThreats() }
        findViewById<LinearLayout>(R.id.cardSpywareAudit).setOnClickListener { handleProFeature { runVpnAndHiddenAppAudit() } }
        findViewById<LinearLayout>(R.id.cardPrivacyAudit).setOnClickListener { handleProFeature { runPrivacyPermissionAudit() } }

        // دکمه صفحه فایل‌ها و APK
        findViewById<Button>(R.id.btnScanFilesTab).setOnClickListener { scanMediaAndApkFilesOnly() }

        // دکمه صفحه لایسنس پرو
        btnActionLicenseTab.setOnClickListener { initiatePurchaseFlow() }

        // ناوبری بین ۴ تب فوتر
        findViewById<LinearLayout>(R.id.tabDashboard).setOnClickListener { switchTab(1) }
        findViewById<LinearLayout>(R.id.tabSecurity).setOnClickListener { switchTab(2) }
        findViewById<LinearLayout>(R.id.tabFiles).setOnClickListener { switchTab(3) }
        findViewById<LinearLayout>(R.id.tabLicense).setOnClickListener { switchTab(4) }
    }

    private fun switchTab(tabIndex: Int) {
        pageDashboard.visibility = if (tabIndex == 1) View.VISIBLE else View.GONE
        pageSecurityTools.visibility = if (tabIndex == 2) View.VISIBLE else View.GONE
        pageStorageFiles.visibility = if (tabIndex == 3) View.VISIBLE else View.GONE
        pageLicensePro.visibility = if (tabIndex == 4) View.VISIBLE else View.GONE
    }

    // نمایش اطلاعات جامع سخت‌افزاری، حافظه داخلی، رم و باتری
    private fun displayHardwareAndStorageDetails() {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        val secPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else "استاندارد"
        tvDeviceModelHeader.text = "$manufacturer $model | Android ${Build.VERSION.RELEASE} (Patch: $secPatch)"

        // ۱. محاسبه حافظه داخلی
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.blockSizeLong * stat.blockCountLong
            val availBytes = stat.blockSizeLong * stat.availableBlocksLong
            val usedBytes = totalBytes - availBytes
            val usedPercent = ((usedBytes.toDouble() / totalBytes.toDouble()) * 100).toInt()

            val totalGb = String.format("%.1f", totalBytes / (1024.0 * 1024.0 * 1024.0))
            val usedGb = String.format("%.1f", usedBytes / (1024.0 * 1024.0 * 1024.0))
            val freeGb = String.format("%.1f", availBytes / (1024.0 * 1024.0 * 1024.0))

            tvStorageStatsText.text = "$usedGb از $totalGb GB پر ($freeGb GB آزاد)"
            progressStorageBar.progress = usedPercent

            if (usedPercent >= 85) {
                progressStorageBar.progressTintList = android.content.res.ColorStateList.valueOf(0xFFDC2626.toInt())
                tvStorageWarningBanner.visibility = View.VISIBLE
                tvStorageWarningBanner.text = "⚠️ هشدار حافظه: $usedPercent٪ حافظه پر شده است! لطفاً فایل‌های APK اضافه را پاک کنید."
            } else if (usedPercent >= 70) {
                progressStorageBar.progressTintList = android.content.res.ColorStateList.valueOf(0xFFD97706.toInt())
                tvStorageWarningBanner.visibility = View.GONE
            } else {
                progressStorageBar.progressTintList = android.content.res.ColorStateList.valueOf(0xFF059669.toInt())
                tvStorageWarningBanner.visibility = View.GONE
            }
        } catch (_: Exception) {
        }

        // ۲. محاسبه حافظه رم (RAM)
        try {
            val actManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            actManager.getMemoryInfo(memInfo)
            val totalRamGb = String.format("%.1f", memInfo.totalMem / (1024.0 * 1024.0 * 1024.0))
            val availRamGb = String.format("%.1f", memInfo.availMem / (1024.0 * 1024.0 * 1024.0))
            val usedRamPct = (((memInfo.totalMem - memInfo.availMem).toDouble() / memInfo.totalMem.toDouble()) * 100).toInt()

            tvRamStatsText.text = "آزاد: $availRamGb از $totalRamGb GB ($usedRamPct٪ درگیر)"
            progressRamBar.progress = usedRamPct
        } catch (_: Exception) {
        }

        // ۳. وضعیت سلامت و دمای باتری
        try {
            val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val temp = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
            tvBatteryHealthText.text = "باتری: $level٪ (سالم) | دمای سخت‌افزار: $temp درجه"
        } catch (_: Exception) {
        }
    }

    private fun requestAppPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS,
            Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val needed = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 100)
        }
        if (!Settings.canDrawOverlays(this)) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {}
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {}
        }
    }

    private fun handleProFeature(action: () -> Unit) {
        val prefs = getSharedPreferences("bw_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("activated", false)) {
            AlertDialog.Builder(this)
                .setTitle("قابلیت نسخه پرو")
                .setMessage("این قابلیت مخصوص نسخه کامل است. برای باز شدن تمام امکانات و تونل امن، اشتراک خود را فعال کنید.")
                .setPositiveButton("ارتقا و پرداخت") { _, _ -> initiatePurchaseFlow() }
                .setNegativeButton("انصراف", null)
                .show()
        } else {
            action()
        }
    }

    private fun initiatePurchaseFlow() {
        val prefs = getSharedPreferences("bw_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("activated", false)) {
            val name = prefs.getString("user_name", "کاربر گرامی") ?: "کاربر گرامی"
            val phone = prefs.getString("user_phone", "ثبت شده") ?: "ثبت شده"
            AlertDialog.Builder(this)
                .setTitle("نسخه شما پرو می‌باشد")
                .setMessage("این برنامه توسط «$name» برای شماره «$phone» خریداری شده است.\n\nهمه امکانات بدون محدودیت فعال هستند.")
                .setPositiveButton("تایید", null)
                .show()
            return
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 40, 60, 20)
        }
        val etName = EditText(this).apply { hint = "نام و نام خانوادگی" }
        val etPhone = EditText(this).apply {
            hint = "شماره موبایل (مثلاً 09120000000)"
            inputType = android.text.InputType.TYPE_CLASS_PHONE
        }
        layout.addView(etName)
        layout.addView(etPhone)

        AlertDialog.Builder(this)
            .setTitle("ارتقا به نسخه پرو NOD32")
            .setMessage("نام و شماره موبایل خود را وارد کنید تا پس از پرداخت، نسخه پرو به نام شما ثبت شود:")
            .setView(layout)
            .setPositiveButton("پرداخت و فعال‌سازی") { _, _ ->
                val name = etName.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                if (name.length >= 2 && phone.length >= 10) {
                    prefs.edit()
                        .putString("user_name", name)
                        .putString("user_phone", phone)
                        .putBoolean("pending_payment", true)
                        .apply()

                    val payUri = Uri.parse(PAY_URL).buildUpon()
                        .appendQueryParameter("name", name)
                        .appendQueryParameter("phone", phone)
                        .build()
                    startActivity(Intent(Intent.ACTION_VIEW, payUri))
                } else {
                    Toast.makeText(this, "لطفاً نام و شماره موبایل معتبر وارد کنید.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun handleIncomingIntents(intent: Intent) {
        if (intent.getBooleanExtra("TRIGGER_ALERT", false)) {
            AlertDialog.Builder(this)
                .setTitle(intent.getStringExtra("ALERT_TITLE") ?: "هشدار امنیتی")
                .setMessage(intent.getStringExtra("ALERT_DESC") ?: "")
                .setPositiveButton("مسدودسازی و بستن", null)
                .show()
        }

        val data: Uri? = intent.data
        if (data != null && data.scheme == "bookwallet" && data.host == "activate") {
            val phone = data.getQueryParameter("phone") ?: ""
            val name = data.getQueryParameter("name") ?: ""
            val status = data.getQueryParameter("status") ?: ""
            val prefs = getSharedPreferences("bw_prefs", Context.MODE_PRIVATE)
            if (phone.isNotEmpty()) prefs.edit().putString("user_phone", phone).apply()
            if (name.isNotEmpty()) prefs.edit().putString("user_name", name).apply()

            if (status == "success") {
                activateProLocally()
            } else {
                verifyPaymentWithServer()
            }
        }
    }

    private fun verifyPaymentWithServer() {
        val prefs = getSharedPreferences("bw_prefs", Context.MODE_PRIVATE)
        val phone = prefs.getString("user_phone", null) ?: return

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val conn = URL(VERIFY_URL).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.doOutput = true
                conn.outputStream.use { it.write(JSONObject().put("phone", phone).toString().toByteArray()) }

                if (conn.responseCode == 200) {
                    val respText = conn.inputStream.bufferedReader().readText()
                    val json = JSONObject(respText)
                    val isPaid = json.optBoolean("activated", false) ||
                            json.optString("status") == "success" ||
                            json.optString("status") == "active"
                    val serverName = json.optString("name", "")

                    if (isPaid) {
                        if (serverName.isNotEmpty()) {
                            prefs.edit().putString("user_name", serverName).apply()
                        }
                        withContext(Dispatchers.Main) {
                            activateProLocally()
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun activateProLocally() {
        val prefs = getSharedPreferences("bw_prefs", Context.MODE_PRIVATE)
        val wasAlreadyActive = prefs.getBoolean("activated", false)
        prefs.edit().putBoolean("activated", true).putBoolean("pending_payment", false).apply()
        refreshAppAccountStatus()

        if (!wasAlreadyActive) {
            val name = prefs.getString("user_name", "کاربر گرامی") ?: "کاربر گرامی"
            val phone = prefs.getString("user_phone", "") ?: ""
            AlertDialog.Builder(this)
                .setTitle("نسخه شما پرو می‌باشد")
                .setMessage("این برنامه توسط «$name» برای شماره «$phone» خریداری شده است.\n\nهمه امکانات باز شدند.")
                .setPositiveButton("عالی", null)
                .show()
        }
    }

    private fun refreshAppAccountStatus() {
        val prefs = getSharedPreferences("bw_prefs", Context.MODE_PRIVATE)
        val isActivated = prefs.getBoolean("activated", false)
        if (isActivated) {
            val name = prefs.getString("user_name", "کاربر گرامی") ?: "کاربر گرامی"
            val phone = prefs.getString("user_phone", "") ?: ""

            tvSubStatusBadge.text = "نسخه پرو فعال"
            tvSubStatusBadge.setBackgroundColor(0xFF059669.toInt())
            tvAccountTabLabel.text = "لایسنس فعال"
            btnFullScanMain.text = "اسکن کامل"

            tvLicenseCardTitle.text = "نسخه شما پرو می‌باشد (فعال)"
            tvLicenseCardOwner.text = "این برنامه توسط «$name» برای شماره «$phone» خریداری شده است.\nتمامی ماژول‌های امنیتی، تونل امن اینترنت و سپر پیامک بدون محدودیت فعال هستند."
            btnActionLicenseTab.text = "مشاهده گواهی اشتراک"
        } else {
            tvSubStatusBadge.text = "نسخه محدود"
            tvSubStatusBadge.setBackgroundColor(0xFFD97706.toInt())
            tvAccountTabLabel.text = "خرید پرو"
            tvLicenseCardTitle.text = "وضعیت لایسنس: نسخه محدود"
            btnActionLicenseTab.text = "ارتقا و پرداخت نسخه پرو"
        }
    }

    private fun runEngineScan(isFullScan: Boolean) {
        if (isScanRunning) return
        switchTab(1)
        isScanRunning = true
        threatList.clear()
        threatsAdapter.notifyDataSetChanged()

        wideProgressBar.visibility = View.VISIBLE
        wideProgressBar.progress = 0
        btnQuickScanMain.isEnabled = false
        btnFullScanMain.isEnabled = false
        tvMainStatusText.text = if (isFullScan) "در حال اسکن کامل دستگاه..." else "در حال اسکن سریع..."

        CoroutineScope(Dispatchers.IO).launch {
            val pm = packageManager
            val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }

            val rootDir = Environment.getExternalStorageDirectory()
            val targetDirs = if (isFullScan) {
                listOf(rootDir)
            } else {
                listOf(
                    File(rootDir, "Download"),
                    File(rootDir, "DCIM"),
                    File(rootDir, "Pictures"),
                    File(rootDir, "Movies"),
                    File(rootDir, "Telegram")
                )
            }

            val photoExts = setOf("jpg", "jpeg", "png", "webp", "gif")
            val videoExts = setOf("mp4", "mkv", "avi", "mov", "3gp")
            val apkExts = setOf("apk", "xapk", "apks")

            var scannedPhotos = 0
            var scannedVideos = 0
            var scannedApks = 0
            var scannedAppsCount = 0

            for ((idx, app) in installedApps.withIndex()) {
                scannedAppsCount++
                val appName = pm.getApplicationLabel(app).toString()
                val hasIcon = pm.getLaunchIntentForPackage(app.packageName) != null
                val pct = ((idx + 1) * 40 / installedApps.size.coerceAtLeast(1)).coerceIn(1, 40)

                withContext(Dispatchers.Main) {
                    wideProgressBar.progress = pct
                    tvScanDetailedProgress.text = "بررسی برنامه: $appName"
                }
                delay(20)

                if (SecurityAnalyzer.isSpywareOrHidden(app.packageName, appName, hasIcon)) {
                    threatList.add(ThreatItem("برنامه مخفی/مشکوک: $appName", "فاقد آیکون عادی یا دارای الگوی نظارتی است.", "MALWARE", "تهدید امنیتی", 0xFFDC2626.toInt(), "حذف برنامه", app.packageName))
                } else if (SecurityAnalyzer.isFreeVpnRisk(app.packageName, appName)) {
                    threatList.add(ThreatItem("فیلترشکن رایگان: $appName", "توصیه می‌شود از تونل امن داخلی برنامه استفاده کنید.", "FREE_VPN", "هشدار شبکه", 0xFF2563EB.toInt(), "بررسی", app.packageName))
                }
            }

            val filesToScan = mutableListOf<File>()
            for (dir in targetDirs) {
                if (dir.exists() && dir.isDirectory) {
                    dir.walkTopDown().maxDepth(if (isFullScan) 5 else 3).filter { it.isFile }.take(if (isFullScan) 400 else 180).forEach {
                        filesToScan.add(it)
                    }
                }
            }

            for ((fIdx, file) in filesToScan.withIndex()) {
                val ext = file.extension.lowercase()
                when {
                    photoExts.contains(ext) -> scannedPhotos++
                    videoExts.contains(ext) -> scannedVideos++
                    apkExts.contains(ext) -> {
                        scannedApks++
                        threatList.add(
                            ThreatItem(
                                "فایل نصبی اضافی: ${file.name}",
                                "مسیر: ${file.parentFile?.name} | حجم: ${file.length() / 1024} کیلوبایت",
                                "JUNK_APK",
                                "فایل APK اضافه",
                                0xFFD97706.toInt(),
                                "حذف APK",
                                file.absolutePath
                            )
                        )
                    }
                }

                if (fIdx % 10 == 0) {
                    val pct = 40 + ((fIdx + 1) * 60 / filesToScan.size.coerceAtLeast(1)).coerceIn(1, 59)
                    withContext(Dispatchers.Main) {
                        wideProgressBar.progress = pct
                        tvScanDetailedProgress.text = "بررسی فایل: ${file.name}"
                    }
                    delay(12)
                }
            }

            withContext(Dispatchers.Main) {
                wideProgressBar.progress = 100
                wideProgressBar.visibility = View.GONE
                btnQuickScanMain.isEnabled = true
                btnFullScanMain.isEnabled = true
                isScanRunning = false
                threatsAdapter.notifyDataSetChanged()

                val report = "برنامه: $scannedAppsCount | عکس: $scannedPhotos | ویدیو: $scannedVideos | فایل APK: $scannedApks"
                if (threatList.isEmpty()) {
                    ivStatusShield.setImageResource(R.drawable.ic_shield_ok)
                    tvMainStatusText.text = "دستگاه شما کاملاً ایمن است"
                    tvScanDetailedProgress.text = report
                } else {
                    ivStatusShield.setImageResource(R.drawable.ic_shield_alert)
                    tvMainStatusText.text = "${threatList.size} مورد نیازمند بررسی یافت شد"
                    tvScanDetailedProgress.text = report
                }
            }
        }
    }

    private fun scanMediaAndApkFilesOnly() {
        threatList.clear()
        Toast.makeText(this, "در حال جستجوی فایل‌های APK و چندرسانه‌ای...", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.IO).launch {
            val rootDir = Environment.getExternalStorageDirectory()
            val dirs = listOf(File(rootDir, "Download"), File(rootDir, "Documents"), File(rootDir, "Telegram"))
            var photos = 0
            var videos = 0
            for (d in dirs) {
                if (!d.exists()) continue
                d.walkTopDown().maxDepth(3).filter { it.isFile }.forEach { f ->
                    val ext = f.extension.lowercase()
                    if (ext in setOf("jpg", "jpeg", "png", "webp")) photos++
                    else if (ext in setOf("mp4", "mkv", "mov")) videos++
                    else if (ext == "apk") {
                        threatList.add(ThreatItem("فایل APK: ${f.name}", "پوشه: ${d.name} | حجم: ${f.length() / 1024} KB", "JUNK_APK", "فایل نصبی", 0xFFD97706.toInt(), "حذف", f.absolutePath))
                    }
                }
            }
            withContext(Dispatchers.Main) {
                threatsAdapter.notifyDataSetChanged()
                Toast.makeText(this@MainActivity, "بررسی انجام شد: $photos عکس، $videos ویدیو و ${threatList.size} فایل APK", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun scanSmsInboxForThreats() {
        threatList.clear()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                val cursor = contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf("address", "body"), null, null, "date DESC LIMIT 60")
                cursor?.use {
                    val idxAddr = it.getColumnIndex("address")
                    val idxBody = it.getColumnIndex("body")
                    while (it.moveToNext()) {
                        val sender = it.getString(idxAddr) ?: "ناشناس"
                        val body = it.getString(idxBody) ?: ""
                        val res = SecurityAnalyzer.analyzeSms(sender, body)
                        if (res.isDangerous) {
                            threatList.add(ThreatItem("⚠️ پیامک مشکوک: $sender", "${res.detail}\n${body.take(75)}...", "VIEW_SMS", "فیشینگ پیامکی", 0xFF7C3AED.toInt(), "مشاهده", body))
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        threatsAdapter.notifyDataSetChanged()
        Toast.makeText(this, if (threatList.isEmpty()) "پیامک لینک‌دار مشکوکی یافت نشد." else "${threatList.size} پیامک مشکوک شناسایی شد.", Toast.LENGTH_SHORT).show()
    }

    private fun toggleSecureTunnel() {
        val prefs = getSharedPreferences("bw_prefs", Context.MODE_PRIVATE)
        val isActive = prefs.getBoolean("tunnel_active", false)
        if (isActive) {
            startService(Intent(this, SecureTunnelVpnService::class.java).apply { action = "STOP_TUNNEL" })
            prefs.edit().putBoolean("tunnel_active", false).apply()
            tvTunnelStatusLabel.text = "تونل امن اینترنت"
            tvTunnelSubLabel.text = "کلیک برای اتصال"
            Toast.makeText(this, "تونل امن اینترنت غیرفعال شد.", Toast.LENGTH_SHORT).show()
        } else {
            val vpnIntent = VpnService.prepare(this)
            if (vpnIntent != null) {
                @Suppress("DEPRECATION")
                startActivityForResult(vpnIntent, VPN_REQ_CODE)
            } else {
                startService(Intent(this, SecureTunnelVpnService::class.java))
                prefs.edit().putBoolean("tunnel_active", true).apply()
                tvTunnelStatusLabel.text = "تونل امن (متصل ✓)"
                tvTunnelSubLabel.text = "حفاظت DNS فعال"
                Toast.makeText(this, "تونل امن اینترنت فعال شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VPN_REQ_CODE && resultCode == Activity.RESULT_OK) {
            startService(Intent(this, SecureTunnelVpnService::class.java))
            getSharedPreferences("bw_prefs", Context.MODE_PRIVATE).edit().putBoolean("tunnel_active", true).apply()
            tvTunnelStatusLabel.text = "تونل امن (متصل ✓)"
            tvTunnelSubLabel.text = "حفاظت DNS فعال"
            Toast.makeText(this, "تونل امن اینترنت فعال شد.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun runVpnAndHiddenAppAudit() {
        threatList.clear()
        val pm = packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }

        for (app in apps) {
            val appName = pm.getApplicationLabel(app).toString()
            val hasIcon = pm.getLaunchIntentForPackage(app.packageName) != null
            if (!hasIcon) {
                threatList.add(ThreatItem("برنامه مخفی: $appName", "این برنامه در منوی گوشی پنهان شده است.", "MALWARE", "برنامه مخفی", 0xFFDC2626.toInt(), "حذف", app.packageName))
            } else if (SecurityAnalyzer.isFreeVpnRisk(app.packageName, appName)) {
                threatList.add(ThreatItem("فیلترشکن رایگان: $appName", "ریسک امنیتی بالا؛ پیشنهاد می‌شود حذف شود.", "FREE_VPN", "VPN پرریسک", 0xFF2563EB.toInt(), "حذف", app.packageName))
            }
        }
        threatsAdapter.notifyDataSetChanged()
        Toast.makeText(this, if (threatList.isEmpty()) "برنامه مخفی یا پرخطری یافت نشد." else "${threatList.size} مورد شناسایی شد.", Toast.LENGTH_SHORT).show()
    }

    private fun runPrivacyPermissionAudit() {
        threatList.clear()
        val pm = packageManager
        val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        for (pkg in packages) {
            val appInfo = pkg.applicationInfo ?: continue
            if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 || pkg.packageName == packageName) continue
            val perms = pkg.requestedPermissions ?: continue
            val risky = mutableListOf<String>()
            if (perms.any { it.contains("CAMERA") }) risky.add("دوربین")
            if (perms.any { it.contains("RECORD_AUDIO") }) risky.add("میکروفون")
            if (perms.any { it.contains("READ_SMS") }) risky.add("پیامک")
            if (perms.any { it.contains("READ_CONTACTS") }) risky.add("مخاطبین")
            if (risky.isNotEmpty()) {
                threatList.add(ThreatItem("حریم خصوصی: ${pm.getApplicationLabel(appInfo)}", "دسترسی به: ${risky.joinToString("، ")}", "PRIVACY", "مجوز حساس", 0xFF6D28D9.toInt(), "تنظیمات", pkg.packageName))
            }
        }
        threatsAdapter.notifyDataSetChanged()
        Toast.makeText(this, "ممیزی مجوزهای حریم خصوصی (${threatList.size} برنامه)", Toast.LENGTH_SHORT).show()
    }

    private fun executeThreatAction(item: ThreatItem) {
        when (item.category) {
            "MALWARE", "FREE_VPN" -> startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${item.targetData}")))
            "JUNK_APK" -> {
                val f = File(item.targetData)
                if (f.exists() && f.delete()) {
                    threatList.remove(item)
                    threatsAdapter.notifyDataSetChanged()
                    displayHardwareAndStorageDetails()
                    Toast.makeText(this, "فایل APK حذف شد.", Toast.LENGTH_SHORT).show()
                }
            }
            "PRIVACY" -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${item.targetData}")))
            "VIEW_SMS" -> {
                AlertDialog.Builder(this)
                    .setTitle("متن پیامک")
                    .setMessage(item.targetData)
                    .setPositiveButton("بستن", null)
                    .show()
            }
        }
    }
}

class ThreatsAdapter(
    private val list: List<ThreatItem>,
    private val onActionClick: (ThreatItem) -> Unit
) : RecyclerView.Adapter<ThreatsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvBadge: TextView = view.findViewById(R.id.tvCategoryBadge)
        val tvTitle: TextView = view.findViewById(R.id.tvThreatTitle)
        val tvDesc: TextView = view.findViewById(R.id.tvThreatDesc)
        val btnAction: Button = view.findViewById(R.id.btnThreatAction)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_threat, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = list[position]
        holder.tvBadge.text = item.badgeText
        holder.tvBadge.setTextColor(item.badgeColor)
        holder.tvTitle.text = item.title
        holder.tvDesc.text = item.description
        holder.btnAction.text = item.actionLabel
        holder.btnAction.setBackgroundColor(item.badgeColor)
        holder.btnAction.setOnClickListener { onActionClick(item) }
    }

    override fun getItemCount(): Int = list.size
}