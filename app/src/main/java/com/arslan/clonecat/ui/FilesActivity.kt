package com.arslan.clonecat.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Base64
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.arslan.clonecat.R
import com.arslan.clonecat.adapters.FileAdapter
import com.arslan.clonecat.databinding.ActivityFilesBinding
import com.arslan.clonecat.device.DeviceUser
import com.arslan.clonecat.device.FileEntry
import com.arslan.clonecat.device.FileRepository
import com.arslan.clonecat.device.PrivateCredentialStore
import com.arslan.clonecat.device.UserRepository
import com.arslan.clonecat.device.UserType
import com.arslan.clonecat.shortcut.ShortcutRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.io.File

class FilesActivity : BaseActivity() {

    companion object {
        const val EXTRA_USER_ID = "user_id"
        const val EXTRA_USER_NAME = "user_name"
        const val EXTRA_USER_TYPE = "user_type"
        const val EXTRA_USER_RUNNING = "user_running"
        private const val MAX_OPEN_BYTES = 64L * 1024 * 1024
    }

    private lateinit var binding: ActivityFilesBinding
    private lateinit var adapter: FileAdapter
    private lateinit var user: DeviceUser
    private val stack = mutableListOf("")
    private var dirEntries: List<FileEntry> = emptyList()
    private var shownEntries: List<FileEntry> = emptyList()
    private var query = ""

    private val currentDir: String get() = stack.last()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFilesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        user = DeviceUser(
            id = intent.getIntExtra(EXTRA_USER_ID, 0),
            name = intent.getStringExtra(EXTRA_USER_NAME).orEmpty(),
            type = ShortcutRepository.typeOf(intent.getStringExtra(EXTRA_USER_TYPE)),
            running = intent.getBooleanExtra(EXTRA_USER_RUNNING, false),
            unlocked = false
        )
        title = getString(R.string.files_title, user.label(this))

        adapter = FileAdapter(
            onClick = { handleClick(it) },
            onLongClick = { handleLongClick(it) },
            onActions = { showActions(it) }
        )
        binding.fileList.layoutManager = LinearLayoutManager(this)
        binding.fileList.adapter = adapter
        binding.swipeRefresh.setOnRefreshListener { load() }

        binding.searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                if (query.isEmpty()) render(dirEntries) else searchNow()
            }
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    adapter.selectionMode -> exitSelection()
                    query.isNotEmpty() -> binding.searchField.setText("")
                    stack.size > 1 -> {
                        stack.removeAt(stack.lastIndex)
                        load()
                    }
                    else -> finish()
                }
            }
        })

        load()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.files, menu)
        applyMenuVisibility(menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        applyMenuVisibility(menu)
        return super.onPrepareOptionsMenu(menu)
    }

    private fun applyMenuVisibility(menu: Menu) {
        val selection = adapter.selectionMode
        menu.findItem(R.id.action_new_folder)?.isVisible = !selection
        menu.findItem(R.id.action_select)?.isVisible = !selection
        menu.findItem(R.id.action_select_all)?.isVisible = selection
        menu.findItem(R.id.action_copy_selection)?.isVisible = selection
        menu.findItem(R.id.action_move_selection)?.isVisible = selection
        menu.findItem(R.id.action_delete_selection)?.isVisible = selection
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> {
            onBackPressedDispatcher.onBackPressed()
            true
        }
        R.id.action_new_folder -> {
            nameDialog(R.string.action_new_folder, "") { name -> createFolder(name) }
            true
        }
        R.id.action_select -> {
            enterSelection()
            true
        }
        R.id.action_select_all -> {
            adapter.selectAll()
            updateSelectionUi()
            true
        }
        R.id.action_copy_selection -> {
            pickTargetUser(selectedEntries(), move = false)
            true
        }
        R.id.action_move_selection -> {
            pickTargetUser(selectedEntries(), move = true)
            true
        }
        R.id.action_delete_selection -> {
            confirmDelete(selectedEntries())
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun selectedEntries(): List<FileEntry> = shownEntries.filter { adapter.isSelected(it) }

    private fun enterSelection() {
        adapter.setSelectionMode(true)
        updateSelectionUi()
    }

    private fun exitSelection() {
        if (!adapter.selectionMode) return
        adapter.setSelectionMode(false)
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        val selection = adapter.selectionMode
        title = if (selection) {
            getString(R.string.selected_count, adapter.selectedCount())
        } else {
            getString(R.string.files_title, user.label(this))
        }
        binding.toolbar.navigationIcon = if (selection) {
            ContextCompat.getDrawable(this, R.drawable.ic_picon_cancel)
        } else {
            null
        }
        invalidateOptionsMenu()
    }

    private fun handleClick(entry: FileEntry) {
        when {
            adapter.selectionMode -> {
                adapter.toggle(entry)
                updateSelectionUi()
            }
            entry.isDir && query.isNotEmpty() -> jumpTo(entry)
            entry.isDir -> openDir(entry.name)
            else -> openFile(entry)
        }
    }

    private fun handleLongClick(entry: FileEntry) {
        if (!adapter.selectionMode) adapter.setSelectionMode(true)
        adapter.toggle(entry)
        updateSelectionUi()
    }

    private fun openDir(name: String) {
        exitSelection()
        stack.add("$currentDir$name/")
        load()
    }

    private fun jumpTo(entry: FileEntry) {
        exitSelection()
        binding.searchField.setText("")
        stack.clear()
        stack.add("")
        var path = ""
        entry.relPath.split('/').filter { it.isNotEmpty() }.forEach { segment ->
            path += "$segment/"
            stack.add(path)
        }
        load()
    }

    private fun load() {
        binding.swipeRefresh.isRefreshing = true
        lifecycleScope.launch {
            if (!user.running) UserRepository.startUser(user.id)
            if (user.type == UserType.PRIVATE) {
                UserRepository.unlockPrivate(user.id, PrivateCredentialStore.get(this@FilesActivity))
            }
            dirEntries = FileRepository.list(user.id, currentDir)
            binding.swipeRefresh.isRefreshing = false
            if (query.isEmpty()) render(dirEntries) else searchNow()
            renderPath()
        }
    }

    private fun searchNow() {
        val wanted = query
        lifecycleScope.launch {
            val results = FileRepository.search(user.id, currentDir, wanted)
            if (wanted == query) {
                if (adapter.selectionMode) exitSelection()
                render(results)
            }
        }
    }

    private fun render(items: List<FileEntry>) {
        shownEntries = items
        adapter.submit(items)
        binding.emptyView.text = getString(if (query.isNotEmpty()) R.string.no_results else R.string.no_files)
        binding.emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun renderPath() {
        binding.pathBar.removeAllViews()
        val segments = currentDir.trimEnd('/').split('/').filter { it.isNotEmpty() }
        val labels = listOf(user.label(this)) + segments
        labels.forEachIndexed { index, label ->
            val isLast = index == labels.lastIndex
            val view = TextView(this).apply {
                text = if (index == 0) label else "/ $label"
                textSize = 16f
                setTextColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        this,
                        if (isLast) androidx.appcompat.R.attr.colorPrimary
                        else android.R.attr.textColorSecondary
                    )
                )
                if (!isLast) setOnClickListener {
                    exitSelection()
                    binding.searchField.setText("")
                    while (stack.size > index + 1) stack.removeAt(stack.lastIndex)
                    load()
                }
            }
            binding.pathBar.addView(view)
        }
    }

    private fun showActions(entry: FileEntry) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (!entry.isDir) {
            actions += getString(R.string.open) to { openFile(entry) }
        }
        actions += getString(R.string.rename) to {
            nameDialog(R.string.rename, entry.name) { rename(entry, it) }
        }
        actions += getString(R.string.copy_to_user) to { pickTargetUser(listOf(entry), move = false) }
        actions += getString(R.string.move_to_user) to { pickTargetUser(listOf(entry), move = true) }
        actions += getString(R.string.delete) to { confirmDelete(listOf(entry)) }
        MaterialAlertDialogBuilder(this)
            .setTitle(entry.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, index -> actions[index].second() }
            .show()
    }

    private fun openFile(entry: FileEntry) {
        if (entry.isDir) return
        if (entry.size > MAX_OPEN_BYTES) {
            toast(getString(R.string.file_too_large))
            return
        }
        lifecycleScope.launch {
            var opened = false
            runBatch(R.string.opening, listOf(entry), { it.name }) { item ->
                val encoded = FileRepository.readBase64(user.id, item)
                if (encoded != null) opened = viewFile(item, encoded)
            }
            if (!opened) toast(getString(R.string.file_failed))
        }
    }

    private fun viewFile(entry: FileEntry, encoded: String): Boolean = try {
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        val folder = File(cacheDir, "open").apply { mkdirs() }
        val file = File(folder, entry.name.replace('/', '_').replace('\\', '_'))
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(this, "${packageName}.files", file)
        val mime = entry.mime?.takeUnless { it == "application/octet-stream" } ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, entry.name))
        true
    } catch (e: Exception) {
        false
    }

    private fun nameDialog(title: Int, initial: String, onName: (String) -> Unit) {
        val field = EditText(this).apply {
            setText(initial)
            hint = getString(R.string.name_hint)
            setSingleLine(true)
        }
        val container = LinearLayout(this).apply {
            setPadding(48, 16, 48, 0)
            addView(field)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = field.text.toString().trim()
                if (name.isBlank() || '/' in name) toast(getString(R.string.invalid_name)) else onName(name)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun createFolder(name: String) {
        lifecycleScope.launch {
            toast(
                getString(
                    if (FileRepository.makeFolder(user.id, currentDir, name)) R.string.done
                    else R.string.file_failed
                )
            )
            load()
        }
    }

    private fun rename(entry: FileEntry, newName: String) {
        if (newName == entry.name) return
        lifecycleScope.launch {
            toast(
                getString(
                    if (FileRepository.rename(user.id, entry, newName)) R.string.done
                    else R.string.file_failed
                )
            )
            load()
        }
    }

    private fun pickTargetUser(entries: List<FileEntry>, move: Boolean) {
        if (entries.isEmpty()) return
        lifecycleScope.launch {
            val targets = UserRepository.listUsers().filter { it.id != user.id }
            if (targets.isEmpty()) {
                toast(getString(R.string.no_other_user))
                return@launch
            }
            val labels = targets.map { target ->
                "${target.label(this@FilesActivity)} · ${getString(target.type.labelRes)}"
            }.toTypedArray()
            MaterialAlertDialogBuilder(this@FilesActivity)
                .setTitle(if (move) R.string.move_to_user else R.string.copy_to_user)
                .setItems(labels) { _, index -> transfer(entries, targets[index], move) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun transfer(entries: List<FileEntry>, target: DeviceUser, move: Boolean) {
        lifecycleScope.launch {
            val failures = mutableListOf<String>()
            val title = if (move) R.string.moving else R.string.copying
            runBatch(title, entries, { it.name }) { item ->
                val ok = if (move) {
                    FileRepository.moveToUser(user.id, item, target.id)
                } else {
                    FileRepository.copyToUser(user.id, item, target.id)
                }
                if (!ok) failures.add(item.name)
            }
            exitSelection()
            if (failures.isEmpty()) {
                toast(getString(if (move) R.string.moved_done else R.string.copied_done, target.label(this@FilesActivity)))
            } else {
                showFailures(if (move) R.string.move_failed_title else R.string.copy_failed_title, failures)
            }
            load()
        }
    }

    private fun confirmDelete(entries: List<FileEntry>) {
        if (entries.isEmpty()) return
        val message = if (entries.size == 1) {
            val entry = entries.first()
            val messageRes = if (entry.isDir) R.string.folder_delete_message else R.string.file_delete_message
            getString(messageRes, entry.name)
        } else {
            getString(R.string.delete_count_message, entries.size)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete)
            .setMessage(message)
            .setPositiveButton(R.string.delete) { _, _ ->
                lifecycleScope.launch {
                    val failures = mutableListOf<String>()
                    runBatch(R.string.deleting, entries, { it.name }) { item ->
                        if (!FileRepository.deleteEntry(user.id, item)) failures.add(item.name)
                    }
                    exitSelection()
                    if (failures.isEmpty()) toast(getString(R.string.done))
                    else showFailures(R.string.delete, failures)
                    load()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
