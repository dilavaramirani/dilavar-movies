package com.sitedeck.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * "Manage Sites" screen: add / edit / delete / reorder / reset sites,
 * plus bulk import from a remote JSON URL (Firebase / GitHub raw, etc.).
 */
class ManageSitesActivity : AppCompatActivity() {

    private lateinit var adapter: SiteManagerAdapter
    private lateinit var etName: EditText
    private lateinit var etUrl: EditText
    private lateinit var etJsonUrl: EditText
    private lateinit var etSyncCode: EditText
    private lateinit var btnAdd: Button
    private lateinit var btnReset: Button
    private lateinit var btnImport: Button
    private lateinit var btnSyncCreate: Button
    private lateinit var btnSyncPull: Button
    private lateinit var btnSyncPush: Button
    private lateinit var etUpdateUrl: EditText
    private lateinit var btnUpdate: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_manage_sites)

        etName = findViewById(R.id.etSiteName)
        etUrl = findViewById(R.id.etSiteUrl)
        etJsonUrl = findViewById(R.id.etJsonUrl)
        etSyncCode = findViewById(R.id.etSyncCode)
        btnAdd = findViewById(R.id.btnAdd)
        btnReset = findViewById(R.id.btnReset)
        btnImport = findViewById(R.id.btnImport)
        btnSyncCreate = findViewById(R.id.btnSyncCreate)
        btnSyncPull = findViewById(R.id.btnSyncPull)
        btnSyncPush = findViewById(R.id.btnSyncPush)
        etUpdateUrl = findViewById(R.id.etUpdateUrl)
        btnUpdate = findViewById(R.id.btnUpdate)

        // Prefill saved sync code
        val prefs = getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE)
        etSyncCode.setText(prefs.getString("sync_id", ""))
        etUpdateUrl.setText(prefs.getString("update_url", Updater.BAKED_UPDATE_URL))

        adapter = SiteManagerAdapter(
            ::refreshList,
            ::showEditDialog,
            ::deleteSite,
            ::moveSite
        )
        val recycler = findViewById<RecyclerView>(R.id.recyclerSites)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter
        refreshList()

        btnAdd.setOnClickListener {
            val name = etName.text.toString().trim()
            val url = etUrl.text.toString().trim()
            if (name.isEmpty() || url.isEmpty()) {
                Toast.makeText(this, "Enter a site name and URL", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            SiteStore.add(this, name, url)
            etName.setText("")
            etUrl.setText("")
            refreshList()
            autoPush()
            Toast.makeText(this, "Site added", Toast.LENGTH_SHORT).show()
        }

        btnReset.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset sites")
                .setMessage("Replace the site list with the built-in sample sites?")
                .setPositiveButton("Reset") { _, _ ->
                    SiteStore.reset(this)
                    refreshList()
                    autoPush()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        btnImport.setOnClickListener {
            importJson(etJsonUrl.text.toString())
        }

        btnSyncCreate.setOnClickListener { syncCreate() }
        btnSyncPull.setOnClickListener { syncPull() }
        btnSyncPush.setOnClickListener { syncPush(manual = true) }
        btnUpdate.setOnClickListener { checkUpdate() }
    }

    // ---------------- In-app updater ----------------

    private fun checkUpdate() {
        getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE).edit()
            .putString("update_url", etUpdateUrl.text.toString().trim()).apply()
        val url = etUpdateUrl.text.toString().trim().ifEmpty { Updater.BAKED_UPDATE_URL }
        btnUpdate.isEnabled = false
        thread {
            try {
                val info = Updater.fetch(url)
                val pi = packageManager.getPackageInfo(packageName, 0)
                if (info.versionCode <= pi.longVersionCode) {
                    runOnUiThread {
                        btnUpdate.isEnabled = true
                        Toast.makeText(this, "You're on the latest version (v${pi.versionName})", Toast.LENGTH_SHORT).show()
                    }
                    return@thread
                }
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Update available")
                        .setMessage(
                            "Dilavar Movies v${info.versionCode} is available.\n" +
                                (if (info.notes.isNotBlank()) info.notes + "\n\n" else "") +
                                "Download and install it now?"
                        )
                        .setPositiveButton("Download & install") { _, _ -> downloadApk(info) }
                        .setNegativeButton("Later") { _, _ -> btnUpdate.isEnabled = true }
                        .show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    btnUpdate.isEnabled = true
                    Toast.makeText(this, "Update check failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun downloadApk(info: Updater.Info) {
        runOnUiThread {
            btnUpdate.text = "Downloading…"
            Toast.makeText(this, "Downloading update…", Toast.LENGTH_SHORT).show()
        }
        thread {
            try {
                val dir = File(getExternalFilesDir("updates") ?: filesDir, "updates")
                dir.mkdirs()
                val f = File(dir, "dilavar-movies-${info.versionCode}.apk")
                Updater.download(info.apkUrl, f)
                runOnUiThread {
                    btnUpdate.isEnabled = true
                    btnUpdate.text = "Check"
                    promptInstall(f)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    btnUpdate.isEnabled = true
                    btnUpdate.text = "Check"
                    Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun promptInstall(file: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "Could not open installer: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun syncId(): String {
        saveSyncId()
        return etSyncCode.text.toString().trim()
    }

    private fun saveSyncId() {
        getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE).edit()
            .putString("sync_id", etSyncCode.text.toString().trim()).apply()
    }

    /** Creates a cloud copy of the current sites and shows the sync code. */
    private fun syncCreate() {
        btnSyncCreate.isEnabled = false
        thread {
            try {
                val code = SyncClient.create(SyncClient.sitesJson(this))
                runOnUiThread {
                    etSyncCode.setText(code)
                    saveSyncId()
                    Toast.makeText(
                        this@ManageSitesActivity,
                        "Sync code: $code — enter it on your other device",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Create failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            runOnUiThread { btnSyncCreate.isEnabled = true }
        }
    }

    /** Pulls the remote list and merges new sites in. */
    private fun syncPull() {
        val code = etSyncCode.text.toString().trim()
        if (code.isEmpty()) {
            Toast.makeText(this, "Enter a sync code first", Toast.LENGTH_SHORT).show()
            return
        }
        saveSyncId()
        btnSyncPull.isEnabled = false
        thread {
            try {
                val imported = SyncClient.parse(SyncClient.fetch(code))
                val added = SiteStore.merge(this, imported)
                runOnUiThread {
                    refreshList()
                    Toast.makeText(this, "Pulled: $added new site(s)", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Pull failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            runOnUiThread { btnSyncPull.isEnabled = true }
        }
    }

    /** Uploads the local list to the cloud copy. */
    private fun syncPush(manual: Boolean) {
        val code = etSyncCode.text.toString().trim()
        if (code.isEmpty()) {
            if (manual) Toast.makeText(this, "Create a sync first (or enter its code)", Toast.LENGTH_SHORT).show()
            return
        }
        saveSyncId()
        thread {
            try {
                SyncClient.update(code, SyncClient.sitesJson(this))
                if (manual) {
                    runOnUiThread {
                        Toast.makeText(this, "Pushed to cloud ✓", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                if (manual) {
                    runOnUiThread {
                        Toast.makeText(this, "Push failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    /** Auto-push after any site change when a sync code is configured. */
    private fun autoPush() {
        val id = getSharedPreferences("sitedeck_prefs", Context.MODE_PRIVATE).getString("sync_id", null)
        if (!id.isNullOrBlank()) {
            thread { try { SyncClient.update(id, SyncClient.sitesJson(this)) } catch (_: Exception) {} }
        }
    }

    private fun refreshList() {
        adapter.setItems(SiteStore.load(this))
    }

    private fun deleteSite(id: Long) {
        SiteStore.delete(this, id)
        refreshList()
        autoPush()
        Toast.makeText(this, "Site deleted", Toast.LENGTH_SHORT).show()
    }

    private fun moveSite(id: Long, delta: Int) {
        SiteStore.move(this, id, delta)
        refreshList()
        autoPush()
    }

    private fun showEditDialog(site: Site) {
        val view = layoutInflater.inflate(R.layout.dialog_edit_site, null)
        val dlgName = view.findViewById<EditText>(R.id.etEditName)
        val dlgUrl = view.findViewById<EditText>(R.id.etEditUrl)
        dlgName.setText(site.name)
        dlgUrl.setText(site.url)

        AlertDialog.Builder(this)
            .setTitle("Edit site")
            .setView(view)
            .setPositiveButton("Save") { _, _ ->
                val n = dlgName.text.toString().trim()
                val u = dlgUrl.text.toString().trim()
                if (n.isNotEmpty() && u.isNotEmpty()) {
                    SiteStore.update(this, site.id, n, u)
                    refreshList()
                    autoPush()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Bulk-sync from a remote JSON array:
     *   [{"name":"X","url":"https://..."}, ...]
     * or an object wrapper: {"sites":[ ... ]}
     */
    private fun importJson(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isEmpty()) {
            Toast.makeText(this, "Paste a JSON URL first", Toast.LENGTH_SHORT).show()
            return
        }
        val normalized = normalizeUrl(url)
        try {
            Uri.parse(normalized)
        } catch (_: Exception) {
            Toast.makeText(this, "Invalid URL", Toast.LENGTH_SHORT).show()
            return
        }

        btnImport.isEnabled = false
        btnImport.text = "Importing…"
        thread {
            var result: String
            try {
                val conn = URL(normalized).openConnection() as HttpURLConnection
                conn.connectTimeout = 12000
                conn.readTimeout = 12000
                conn.setRequestProperty("Accept", "application/json")
                val text = conn.inputStream.bufferedReader().use { it.readText() }

                val trimmed = text.trim()
                val arr = if (trimmed.startsWith("[")) org.json.JSONArray(text)
                else org.json.JSONObject(text).optJSONArray("sites")
                    ?: throw IllegalArgumentException("No sites array found in JSON")

                val imported = mutableListOf<Site>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val n = o.optString("name", "Site $i")
                    val u = o.optString("url", "")
                    if (u.isNotEmpty()) imported.add(Site(0, n, u))
                }
                val added = SiteStore.merge(this@ManageSitesActivity, imported)
                result = "Imported $added new site(s)"
            } catch (e: Exception) {
                result = "Import failed: ${e.message ?: "unknown error"}"
            }
            runOnUiThread {
                btnImport.isEnabled = true
                btnImport.text = getString(R.string.import_btn)
                Toast.makeText(this, result, Toast.LENGTH_LONG).show()
                refreshList()
                autoPush()
            }
        }
    }
}

/** RecyclerView adapter for the Manage Sites list (touch + D-Pad focusable). */
class SiteManagerAdapter(
    private val refresh: () -> Unit,
    private val edit: (Site) -> Unit,
    private val delete: (Long) -> Unit,
    private val move: (Long, Int) -> Unit
) : RecyclerView.Adapter<SiteManagerAdapter.VH>() {

    private val items = mutableListOf<Site>()

    fun setItems(newItems: List<Site>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    class VH(v: android.view.View) : RecyclerView.ViewHolder(v) {
        val tvName: TextView = v.findViewById(R.id.tvName)
        val tvUrl: TextView = v.findViewById(R.id.tvUrl)
        val btnUp: Button = v.findViewById(R.id.btnUp)
        val btnDown: Button = v.findViewById(R.id.btnDown)
        val btnEdit: Button = v.findViewById(R.id.btnEdit)
        val btnDelete: Button = v.findViewById(R.id.btnDelete)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_site_manage, parent, false))

    override fun getItemCount(): Int = items.size

    @SuppressLint("SetTextI18n")
    override fun onBindViewHolder(holder: VH, position: Int) {
        val site = items[position]
        holder.tvName.text = site.name
        holder.tvUrl.text = site.url
        holder.itemView.setOnClickListener { edit(site) }
        holder.btnUp.setOnClickListener { move(site.id, -1) }
        holder.btnDown.setOnClickListener { move(site.id, +1) }
        holder.btnEdit.setOnClickListener { edit(site) }
        holder.btnDelete.setOnClickListener { delete(site.id) }
    }
}
