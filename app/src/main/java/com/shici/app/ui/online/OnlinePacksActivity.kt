package com.shici.app.ui.online

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.shici.app.App
import com.shici.app.data.OnlineWordStore
import com.shici.app.data.PackInfo
import com.shici.app.data.WordImporter
import com.shici.app.databinding.ActivityOnlinePacksBinding
import com.shici.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 在线词库：从项目 GitHub 仓库拉取词包目录，点「下载」后把词包写入本地 Room。
 * 下载过的词包按钮变为「已下载」，之后学习完全离线。
 */
class OnlinePacksActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnlinePacksBinding
    private val repo by lazy { (application as App).repo }
    private val adapter = PackAdapter { pack -> download(pack) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnlinePacksBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.rvPacks.layoutManager = LinearLayoutManager(this)
        binding.rvPacks.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }
        binding.btnRefresh.setOnClickListener { load() }
        binding.btnRetry.setOnClickListener { load() }

        load()
    }

    override fun onResume() {
        super.onResume()
        refreshDownloaded()
    }

    private fun refreshDownloaded() {
        lifecycleScope.launch {
            val ids = repo.books()
                .map { it.code }
                .filter { it.startsWith("ONLINE_") }
                .map { it.removePrefix("ONLINE_") }
                .toSet()
            adapter.setDownloaded(ids)
        }
    }

    private fun load() {
        binding.loadingLayout.visibility = View.VISIBLE
        binding.errorLayout.visibility = View.GONE
        binding.rvPacks.visibility = View.GONE
        binding.tvCacheNote.text = ""

        lifecycleScope.launch {
            try {
                val result = OnlineWordStore.catalog(this@OnlinePacksActivity)
                adapter.submit(result.packs)
                binding.rvPacks.visibility = View.VISIBLE
                binding.tvCacheNote.text =
                    if (result.fromCache) "当前网络不可用，显示的是上次缓存的目录" else ""
                refreshDownloaded()
            } catch (e: Exception) {
                binding.errorLayout.visibility = View.VISIBLE
                binding.tvError.text = e.message ?: "获取在线词库失败"
            } finally {
                binding.loadingLayout.visibility = View.GONE
            }
        }
    }

    private fun download(pack: PackInfo) {
        adapter.setDownloading(pack.id)
        lifecycleScope.launch {
            try {
                val text = OnlineWordStore.pack(pack.file)
                val parsed = withContext(Dispatchers.Default) { WordImporter.parse(pack.file, text) }
                repo.importBook(
                    name = pack.name,
                    desc = pack.desc,
                    words = parsed.words,
                    code = "ONLINE_${pack.id}",
                )
                WidgetUpdater.refresh(this@OnlinePacksActivity)
                adapter.setDownloading(null)
                refreshDownloaded()
                Toast.makeText(
                    this@OnlinePacksActivity,
                    "已导入《${pack.name}》${parsed.words.size} 个词，断网也能背",
                    Toast.LENGTH_LONG,
                ).show()
            } catch (e: Exception) {
                adapter.setDownloading(null)
                Toast.makeText(
                    this@OnlinePacksActivity,
                    e.message ?: "下载失败，请检查网络后重试",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
}
