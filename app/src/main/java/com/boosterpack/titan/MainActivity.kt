package com.boosterpack.titan

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var saves: SaveManager
    private lateinit var gameView: GameView
    private val createSaveRequest = 5201
    private val openSaveRequest = 5202

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableImmersiveMode()
        saves = SaveManager(this)
        gameView = GameView(this, saves.load(), saves)
        setContentView(gameView)
    }

    private fun enableImmersiveMode() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveMode()
    }

    override fun onPause() {
        if (::gameView.isInitialized) gameView.stopLoop()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::gameView.isInitialized) gameView.startLoop()
        enableImmersiveMode()
    }

    override fun onBackPressed() {
        if (::gameView.isInitialized) {
            saves.save(gameView.state)
            Toast.makeText(this, "Progress saved", Toast.LENGTH_SHORT).show()
        }
        super.onBackPressed()
    }

    fun exportSave() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "BoosterPackTitan_Save.json")
        }
        startActivityForResult(intent, createSaveRequest)
    }

    fun importSave() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, openSaveRequest)
    }

    @Deprecated("Deprecated by Android in favor of Activity Result APIs; retained for API 24 compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data!!
        if (requestCode == createSaveRequest) {
            val ok = saves.exportToUri(uri, gameView.state)
            Toast.makeText(this, if (ok) "Save exported" else "Export failed", Toast.LENGTH_SHORT).show()
        } else if (requestCode == openSaveRequest) {
            val imported = saves.importFromUri(uri)
            if (imported == null) Toast.makeText(this, "Invalid save file", Toast.LENGTH_SHORT).show()
            else {
                gameView.replaceState(imported)
                saves.save(imported)
                Toast.makeText(this, "Save imported" , Toast.LENGTH_SHORT).show()
            }
        }
    }
}
