package com.shici.app.ui.words

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.shici.app.App
import com.shici.app.R
import com.shici.app.data.BookWithCount
import com.shici.app.databinding.FragmentWordsBinding
import com.shici.app.ui.online.OnlinePacksActivity
import com.shici.app.widget.WidgetUpdater
import kotlinx.coroutines.launch

class WordsFragment : Fragment(R.layout.fragment_words) {

    private var binding: FragmentWordsBinding? = null
    private val repo get() = (requireActivity().application as App).repo
    private val adapter = WordAdapter()

    private var books: List<BookWithCount> = emptyList()
    private var selectedBook = -1L
    private var filter = 0

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentWordsBinding.bind(view)
        binding = b

        b.rvWords.layoutManager = LinearLayoutManager(requireContext())
        b.rvWords.adapter = adapter

        b.etSearch.doAfterTextChanged { reload() }

        b.btnOnline.setOnClickListener {
            startActivity(Intent(requireContext(), OnlinePacksActivity::class.java))
        }

        b.filterGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            filter = when (checkedId) {
                R.id.btnFilterHard -> 1
                R.id.btnFilterMastered -> 2
                else -> 0
            }
            reload()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshBooks()
    }

    /** 重新读取词书（在线下载 / 删除词书后回到本页时刷新） */
    private fun refreshBooks() {
        val b = binding ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            repo.seedIfNeeded()
            val fresh = repo.books()
            books = fresh
            if (fresh.none { it.id == selectedBook }) {
                selectedBook = fresh.firstOrNull()?.id ?: -1L
            }
            b.bookScroll.visibility = if (fresh.isEmpty()) View.GONE else View.VISIBLE
            buildChips()
            reload()
        }
    }

    private fun buildChips() {
        val b = binding ?: return
        b.bookChips.removeAllViews()
        books.forEach { book ->
            val chip = TextView(requireContext()).apply {
                text = "${book.name} · ${book.wordCount}"
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(13), dp(8), dp(13), dp(8))
                setOnClickListener {
                    selectedBook = book.id
                    filter = 0
                    binding?.filterGroup?.check(R.id.btnFilterAll)
                    buildChips()
                    reload()
                }
                setOnLongClickListener {
                    if (book.code.startsWith("ONLINE_") || book.code.startsWith("CUSTOM_")) {
                        confirmDelete(book)
                        true
                    } else {
                        false
                    }
                }
            }
            val active = book.id == selectedBook
            chip.background = ContextCompat.getDrawable(
                requireContext(),
                if (active) R.drawable.bg_pill_green else R.drawable.bg_pill,
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    requireContext(),
                    if (active) R.color.green_dark else R.color.ink2,
                )
            )
            if (active) chip.setTypeface(null, Typeface.BOLD)

            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            lp.marginEnd = dp(8)
            b.bookChips.addView(chip, lp)
        }
        b.bookScroll.visibility = if (books.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun reload() {
        val b = binding ?: return
        val keyword = b.etSearch.text?.toString()?.trim().orEmpty()
        viewLifecycleOwner.lifecycleScope.launch {
            val list = when {
                keyword.isNotEmpty() -> repo.search(keyword)
                filter == 1 -> repo.hardWords()
                filter == 2 -> repo.masteredWords()
                selectedBook > 0 -> repo.wordsOfBook(selectedBook, 9999)
                else -> emptyList()
            }
            val target = binding ?: return@launch
            adapter.submit(list)
            target.tvCount.text = "共 ${list.size} 个词"
            target.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun confirmDelete(book: BookWithCount) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("删除《${book.name}》？")
            .setMessage("将移除这本词书的 ${book.wordCount} 个词和它们的复习记录，内置词书不受影响。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val ok = repo.deleteBook(book.id)
                    if (ok) {
                        if (selectedBook == book.id) selectedBook = -1L
                        WidgetUpdater.refresh(requireContext())
                        Toast.makeText(requireContext(), "已删除《${book.name}》", Toast.LENGTH_SHORT).show()
                    }
                    refreshBooks()
                }
            }
            .show()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
