package com.arslan.clonecat.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.arslan.clonecat.R
import com.arslan.clonecat.adapters.UserAdapter
import com.arslan.clonecat.databinding.ActivityMainBinding
import com.arslan.clonecat.databinding.DialogCreateUserBinding
import com.arslan.clonecat.device.AppRepository
import com.arslan.clonecat.device.CommandLog
import com.arslan.clonecat.device.DeviceErrors
import com.arslan.clonecat.device.DeviceUser
import com.arslan.clonecat.device.PrivateCredentialStore
import com.arslan.clonecat.device.UserRepository
import com.arslan.clonecat.device.UserType
import com.arslan.clonecat.shell.ShizukuGate
import com.arslan.clonecat.shortcut.ShortcutRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: UserAdapter

    private var users: List<DeviceUser> = emptyList()

    private val clonePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val packages = result.data?.getStringArrayExtra(ClonePickerActivity.RESULT_PACKAGES).orEmpty()
        if (result.resultCode == RESULT_OK && packages.isNotEmpty()) pickTargetUsers(packages.toList())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        adapter = UserAdapter(
            onClick = { user ->
                startActivity(
                    Intent(this, UserDetailActivity::class.java)
                        .putExtra(UserDetailActivity.EXTRA_USER_ID, user.id)
                        .putExtra(UserDetailActivity.EXTRA_USER_NAME, user.label(this@MainActivity))
                        .putExtra(UserDetailActivity.EXTRA_USER_TYPE, user.type.name)
                        .putExtra(UserDetailActivity.EXTRA_USER_RUNNING, user.running)
                )
            },
            onToggleRunning = { user ->
                lifecycleScope.launch {
                    val result = if (user.running) UserRepository.stopUser(user.id) else UserRepository.startUser(user.id)
                    if (!result.success) toast(DeviceErrors.explain(this@MainActivity, result))
                    load()
                }
            },
            onPinScreen = { user ->
                val id = ShortcutRepository.screenIdFor(user.id)
                val icon = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_apps_grid)
                editShortcut(id, user.label(this@MainActivity), icon) {
                    lifecycleScope.launch {
                        val ok = ShortcutRepository.pinUserScreen(this@MainActivity, user)
                        toast(getString(if (ok) R.string.pin_user_apps_requested else R.string.pin_unsupported))
                    }
                }
            }
        )
        binding.userList.layoutManager = LinearLayoutManager(this)
        binding.userList.adapter = adapter
        binding.swipeRefresh.setOnRefreshListener { load() }
        binding.createUserButton.setOnClickListener { showCreateUser() }
        binding.cloneFab.setOnClickListener {
            clonePicker.launch(Intent(this, ClonePickerActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        if (!ShizukuGate.isReady(this)) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        load()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_stop_all_users -> {
            stopAllUsers()
            true
        }
        R.id.action_setup -> {
            startActivity(Intent(this, SetupActivity::class.java))
            true
        }
        R.id.action_command_log -> {
            showCommandLog()
            true
        }
        R.id.action_about -> {
            showAbout()
            true
        }
        R.id.action_donate -> {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(DONATE_URL)))
            true
        }
        R.id.action_private_pin -> {
            showPrivatePinDialog()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun stopAllUsers() {
        lifecycleScope.launch {
            val failures = mutableListOf<String>()
            val finished = runBatch(R.string.stopping, users.filter { it.running && it.id != 0 }, { it.label(this@MainActivity) }) { user ->
                val result = UserRepository.stopUser(user.id)
                if (!result.success) failures.add("${user.label(this@MainActivity)}: ${DeviceErrors.explain(this@MainActivity, result)}")
            }
            if (failures.isNotEmpty()) showFailures(R.string.stop_failed_title, failures)
            else if (finished) toast(getString(R.string.done))
            load()
        }
    }

    private fun showAbout() {
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.app_name)
            .setMessage(getString(R.string.about_message, version, GITHUB_URL))
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.about_open) { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(GITHUB_URL)))
            }
            .show()
    }

    private fun showPrivatePinDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.private_pin_hint)
            if (PrivateCredentialStore.has(this@MainActivity)) setText(PrivateCredentialStore.get(this@MainActivity))
        }
        val padding = (16 * resources.displayMetrics.density).toInt()
        val pattern = PatternView(this).apply { onPattern = { input.setText(it) } }
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(padding, 0, padding, 0)
            addView(input, android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(pattern)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.private_pin_title)
            .setMessage(R.string.private_pin_message)
            .setView(container)
            .setPositiveButton(R.string.private_pin_save) { _, _ ->
                val pin = input.text.toString()
                if (pin.isNotBlank()) {
                    PrivateCredentialStore.save(this, pin)
                    toast(getString(R.string.private_pin_saved))
                }
            }
            .setNeutralButton(R.string.private_pin_clear) { _, _ ->
                PrivateCredentialStore.clear(this)
                toast(getString(R.string.private_pin_cleared))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showCreateUser() {
        val dialog = DialogCreateUserBinding.inflate(layoutInflater)
        val defaultName = getString(R.string.create_user_default_name, users.size)
        dialog.nameField.setText(defaultName)
        dialog.typeClone.visibility = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) View.VISIBLE else View.GONE
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_create_user)
            .setMessage(R.string.create_user_message)
            .setView(dialog.root)
            .setPositiveButton(R.string.create) { _, _ ->
                val type = when (dialog.typeGroup.checkedRadioButtonId) {
                    R.id.typeClone -> UserType.CLONE
                    R.id.typeSecondary -> UserType.SECONDARY
                    else -> UserType.MANAGED
                }
                createUser(dialog.nameField.text.toString().trim().ifBlank { defaultName }, type)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun createUser(name: String, type: UserType) {
        binding.createUserButton.isEnabled = false
        lifecycleScope.launch {
            val result = UserRepository.createUser(name, type)
            binding.createUserButton.isEnabled = true
            toast(if (result.success) getString(R.string.done) else DeviceErrors.explain(this@MainActivity, result))
            load()
        }
    }

    private fun showCommandLog() {
        val log = CommandLog.text()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_command_log)
            .setMessage(log)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.clear_log) { _, _ -> CommandLog.clear() }
            .setNegativeButton(android.R.string.copy) { _, _ ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("CloneCat", log))
            }
            .show()
    }

    private fun load() {
        lifecycleScope.launch {
            users = UserRepository.listUsers()
            adapter.submit(users)
            binding.swipeRefresh.isRefreshing = false
            binding.emptyView.visibility = if (users.isEmpty()) View.VISIBLE else View.GONE
            syncShortcuts(users)
            AppRepository.warm(users.map { it.id })
        }
    }

    private fun pickTargetUsers(packages: List<String>) {
        val targets = users.filter { it.type != UserType.PRIMARY }
        if (targets.isEmpty()) {
            toast(getString(R.string.no_target_users))
            return
        }
        val labels = targets.map { "${it.label(this)} · ${getString(it.type.labelRes)}" }.toTypedArray()
        val checked = BooleanArray(targets.size)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.clone_into_users_title, packages.size))
            .setMultiChoiceItems(labels, checked) { _, index, isChecked -> checked[index] = isChecked }
            .setPositiveButton(R.string.clone) { _, _ ->
                cloneInto(targets.filterIndexed { index, _ -> checked[index] }, packages)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun cloneInto(targets: List<DeviceUser>, packages: List<String>) {
        if (targets.isEmpty()) return
        lifecycleScope.launch {
            val failures = mutableListOf<String>()
            var done = 0
            val jobs = targets.flatMap { user ->
                val installed = AppRepository.appsFor(user.id).map { it.packageName }.toSet()
                (packages - installed).map { user to it }
            }
            val name = { (user, pkg): Pair<DeviceUser, String> -> "${user.label(this@MainActivity)} · $pkg" }
            runBatch(R.string.cloning, jobs, name) { job ->
                val result = AppRepository.install(job.first.id, job.second)
                if (result.success) done++
                else failures.add("${name(job)}: ${DeviceErrors.explain(this@MainActivity, result)}")
            }
            val lost = AppRepository.takeLostPlaySource()
            if (failures.isEmpty()) {
                toast(getString(R.string.clone_done, done))
            } else {
                showFailures(R.string.clone_failed_title, failures)
            }
            warnLostPlaySource(lost)
        }
    }

    private suspend fun syncShortcuts(users: List<DeviceUser>) {
        val known = ShortcutRepository.ids(this)
        if (known.isEmpty()) return
        val touched = known.mapNotNull { it.removePrefix("u").substringBefore(':').toIntOrNull() }
            .toSet()
        val appsByUser = users.filter { it.id in touched }
            .associate { user -> user.id to AppRepository.appsFor(user.id).map { it.packageName }.toSet() }
        ShortcutRepository.sync(this, users, appsByUser)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private companion object {
        const val GITHUB_URL = "https://github.com/AhmetCanArslan/CloneCat"
        const val DONATE_URL = "https://buymeacoffee.com/ahmetcanarslan"
    }
}
