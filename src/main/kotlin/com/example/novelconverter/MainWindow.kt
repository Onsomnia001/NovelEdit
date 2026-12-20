package com.example.novelconverter

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.event.AdjustmentListener
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.ItemListener
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap
import javax.swing.*
import javax.swing.border.TitledBorder
import javax.swing.text.DefaultStyledDocument
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants

class MainWindow : JFrame("NovelEdit · TXT小说转换工具") {

    private val files = mutableListOf<File>()
    private val fileListModel = DefaultListModel<String>()
    private val fileList = JList(fileListModel)
    private val outputDirField = JTextField()

    // 标签一
    private val namesField = JTextField()
    private val enablePronoun = JCheckBox("启用代词转换（他/他的/他自己/他们 → 我/我的/我自己/我们）", true)
    private val resetAtSentence = JCheckBox("按句重置主角状态（保守，推荐）", true)
    private val includePlural = JCheckBox("同时转换复数（他们 → 我们，谨慎）", false)

    // 标签二
    private val modeAB = JRadioButton("A 视角 → B 视角", true)
    private val modeSwap = JRadioButton("人称互换（对话外：他 ↔ 我）", false)
    private val aNameField = JTextField()
    private val bNameField = JTextField()
    private val abPanel = JPanel(GridLayout(0, 1, 4, 4))
    private val swapPanel = JPanel(GridLayout(0, 1, 4, 4))

    // 预览
    private val previewTitle = JLabel("预览：未选择文件")
    private val previewOriginal = JTextPane()
    private val previewConverted = JTextPane()
    private val refreshButton = JButton("刷新预览")
    private val contentCache = ConcurrentHashMap<File, String>()
    private val PREVIEW_LIMIT = 200_000
    private var previewWorker: SwingWorker<*, *>? = null
    private var syncing = false

    private val logArea = JTextArea(12, 80)
    private val startButton = JButton("开始转换")
    private val notebook = JTabbedPane()
    private val splitPane: JSplitPane

    // 改动高亮颜色（柔和砖棕色）
    private val highlightColor = Color(140, 90, 60)

    init {
        defaultCloseOperation = EXIT_ON_CLOSE
        preferredSize = Dimension(1180, 760)
        minimumSize = Dimension(960, 620)
        layout = BorderLayout(10, 10)

        val leftPanel = JPanel(BorderLayout(10, 10))
        leftPanel.add(buildFilePanel(), BorderLayout.NORTH)
        leftPanel.add(buildTabs(), BorderLayout.CENTER)
        leftPanel.add(buildBottom(), BorderLayout.SOUTH)

        splitPane = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, buildPreviewPanel())
        add(splitPane, BorderLayout.CENTER)

        fileList.addListSelectionListener {
            if (!it.valueIsAdjusting) refreshPreview()
        }
        val focusListener = object : FocusAdapter() {
            override fun focusLost(e: FocusEvent?) { refreshPreview() }
        }
        namesField.addFocusListener(focusListener)
        aNameField.addFocusListener(focusListener)
        bNameField.addFocusListener(focusListener)

        val itemListener = ItemListener { refreshPreview() }
        enablePronoun.addItemListener(itemListener)
        resetAtSentence.addItemListener(itemListener)
        includePlural.addItemListener(itemListener)
        modeAB.addActionListener { refreshPreview() }
        modeSwap.addActionListener { refreshPreview() }
        notebook.addChangeListener { refreshPreview() }

        pack()
        splitPane.dividerLocation = 720
        setLocationRelativeTo(null)
    }

    // ==================== 左侧 ====================

    private fun buildFilePanel(): JPanel {
        val panel = JPanel(BorderLayout(6, 6))
        panel.border = TitledBorder("1. TXT 文件")

        val buttons = JPanel(FlowLayout(FlowLayout.LEFT))
        val btnAddFiles = JButton("添加文件")
        val btnAddFolder = JButton("添加文件夹")
        val btnClear = JButton("清空")
        btnAddFiles.addActionListener { addFiles() }
        btnAddFolder.addActionListener { addFolder() }
        btnClear.addActionListener { clearFiles() }
        buttons.add(btnAddFiles)
        buttons.add(btnAddFolder)
        buttons.add(btnClear)

        val scroll = JScrollPane(fileList)
        scroll.preferredSize = Dimension(680, 100)

        panel.add(buttons, BorderLayout.NORTH)
        panel.add(scroll, BorderLayout.CENTER)
        return panel
    }

    private fun buildTabs(): JTabbedPane {
        val tab1 = JPanel(GridLayout(0, 1, 4, 4))
        tab1.border = BorderFactory.createEmptyBorder(8, 8, 8, 8)
        tab1.add(JLabel("主角名字（多个用逗号/顿号/空格分隔）"))
        tab1.add(namesField)
        tab1.add(enablePronoun)
        tab1.add(resetAtSentence)
        tab1.add(includePlural)
        tab1.add(JLabel("<html>说明：对话外把主角名替换为「我」，主角出现后把「他/他的/他自己」替换为「我/我的/我自己」；对话内保持不动；「她」不变。</html>"))

        val tab2 = JPanel(BorderLayout(4, 4))
        tab2.border = BorderFactory.createEmptyBorder(8, 8, 8, 8)

        val modeBar = JPanel(FlowLayout(FlowLayout.LEFT))
        val bg = ButtonGroup()
        bg.add(modeAB)
        bg.add(modeSwap)
        modeBar.add(modeAB)
        modeBar.add(modeSwap)
        tab2.add(modeBar, BorderLayout.NORTH)

        abPanel.add(JLabel("当前视角主角 A（原文中「我」指谁）："))
        abPanel.add(aNameField)
        abPanel.add(JLabel("目标视角主角 B（切换后「我」指谁）："))
        abPanel.add(bNameField)
        val tipAB = JLabel("<html>说明：对话外「我 → A」「B → 我」；对话内保持不动；原文中 A 视角下指代 B 的「他」不会被自动改成「我」，需人工校对。</html>")
        tipAB.foreground = Color.GRAY
        abPanel.add(tipAB)

        val tipSwap1 = JLabel("<html><b>人称互换（对话外：他 ↔ 我）</b></html>")
        val tipSwap2 = JLabel("<html>说明：对话外单字「他」→「我」，「我」→「他」，双向互换；对话内保持不动；「她」不变；不处理「他的/我的/他自己/他们」等长代词。</html>")
        tipSwap2.foreground = Color.GRAY
        swapPanel.add(tipSwap1)
        swapPanel.add(tipSwap2)

        val contentPanel = JPanel(GridLayout(1, 1))
        contentPanel.add(abPanel)
        contentPanel.add(swapPanel)
        swapPanel.isVisible = false
        tab2.add(contentPanel, BorderLayout.CENTER)

        modeAB.addActionListener {
            abPanel.isVisible = true
            swapPanel.isVisible = false
            contentPanel.revalidate()
            contentPanel.repaint()
        }
        modeSwap.addActionListener {
            abPanel.isVisible = false
            swapPanel.isVisible = true
            contentPanel.revalidate()
            contentPanel.repaint()
        }

        notebook.addTab("第三人称 → 第一人称", tab1)
        notebook.addTab("视角互换", tab2)
        return notebook
    }

    private fun buildBottom(): JPanel {
        val panel = JPanel(BorderLayout(6, 6))

        val outPanel = JPanel(BorderLayout(6, 6))
        outPanel.border = TitledBorder("输出文件夹")
        val browse = JButton("浏览")
        browse.addActionListener {
            val chooser = JFileChooser()
            chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                outputDirField.text = chooser.selectedFile.absolutePath
            }
        }
        outPanel.add(outputDirField, BorderLayout.CENTER)
        outPanel.add(browse, BorderLayout.EAST)
        panel.add(outPanel, BorderLayout.NORTH)

        val actions = JPanel(FlowLayout(FlowLayout.LEFT))
        startButton.addActionListener { start() }
        actions.add(startButton)
        panel.add(actions, BorderLayout.CENTER)

        val logPanel = JPanel(BorderLayout())
        logPanel.border = TitledBorder("日志")
        logArea.isEditable = false
        logPanel.add(JScrollPane(logArea), BorderLayout.CENTER)
        panel.add(logPanel, BorderLayout.SOUTH)

        return panel
    }

    // ==================== 右侧预览 ====================

    private fun buildPreviewPanel(): JPanel {
        val panel = JPanel(BorderLayout(6, 6))
        panel.border = TitledBorder("预览（前 $PREVIEW_LIMIT 字符）")

        val top = JPanel(BorderLayout(4, 4))
        top.add(previewTitle, BorderLayout.CENTER)
        refreshButton.addActionListener { refreshPreview() }
        top.add(refreshButton, BorderLayout.EAST)
        panel.add(top, BorderLayout.NORTH)

        previewOriginal.isEditable = false
        previewConverted.isEditable = false

        val origScroll = JScrollPane(previewOriginal)
        val convScroll = JScrollPane(previewConverted)

        val origBar = origScroll.verticalScrollBar
        val convBar = convScroll.verticalScrollBar
        val syncListener = AdjustmentListener { e ->
            if (syncing) return@AdjustmentListener
            syncing = true
            try {
                val src = e.source as JScrollBar
                val dst = if (src === origBar) convBar else origBar
                val srcRange = (src.maximum - src.visibleAmount).coerceAtLeast(1)
                val dstRange = (dst.maximum - dst.visibleAmount).coerceAtLeast(1)
                val ratio = src.value.toDouble() / srcRange
                val target = (ratio * dstRange).toInt()
                    .coerceIn(dst.minimum, (dst.maximum - dst.visibleAmount).coerceAtLeast(dst.minimum))
                dst.value = target
            } finally {
                syncing = false
            }
        }
        origBar.addAdjustmentListener(syncListener)
        convBar.addAdjustmentListener(syncListener)

        val origPanel = JPanel(BorderLayout())
        origPanel.border = TitledBorder("原文（棕色字 = 被改动位置）")
        origPanel.add(origScroll, BorderLayout.CENTER)

        val convPanel = JPanel(BorderLayout())
        convPanel.border = TitledBorder("转换后（棕色字 = 改动结果）")
        convPanel.add(convScroll, BorderLayout.CENTER)

        val split = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, origPanel, convPanel)
        split.resizeWeight = 0.5
        panel.add(split, BorderLayout.CENTER)

        return panel
    }

    private fun refreshPreview() {
        previewWorker?.cancel(true)

        val idx = fileList.selectedIndex
        if (idx < 0 || idx >= files.size) {
            previewTitle.text = "预览：未选择文件"
            setStyledText(previewOriginal, "", emptyList())
            setStyledText(previewConverted, "", emptyList())
            return
        }

        val file = files[idx]

        val tabIndex = notebook.selectedIndex
        val names = namesField.text.split(Regex("[,，、;；\\s]+")).filter { it.isNotBlank() }
        val a = aNameField.text.trim()
        val b = bNameField.text.trim()
        val ep = enablePronoun.isSelected
        val rs = resetAtSentence.isSelected
        val ip = includePlural.isSelected
        val isAB = modeAB.isSelected

        previewTitle.text = "预览：${file.name}（生成中...）"

        val worker = object : SwingWorker<Triple<String, String, Pair<List<IntRange>, List<IntRange>>>, Void>() {
            override fun doInBackground(): Triple<String, String, Pair<List<IntRange>, List<IntRange>>> {
                val text = contentCache.computeIfAbsent(file) {
                    val enc = EncodingDetector.detect(it)
                    readLimited(it, enc, PREVIEW_LIMIT)
                }

                val converted = when {
                    tabIndex == 0 -> {
                        if (names.isEmpty()) ""
                        else Converter.convertToFirst(text, names, ep, rs, ip).text
                    }
                    isAB -> {
                        if (a.isEmpty() || b.isEmpty()) ""
                        else Converter.switchPerspective(text, a, b).text
                    }
                    else -> Converter.swapHeMe(text).text
                }

                val ranges = if (converted.isEmpty()) {
                    Pair(emptyList<IntRange>(), emptyList<IntRange>())
                } else {
                    diffRanges(text, converted)
                }
                return Triple(text, converted, ranges)
            }

            override fun done() {
                if (isCancelled) return
                try {
                    val (orig, conv, ranges) = get()
                    val (origRanges, convRanges) = ranges
                    if (conv.isEmpty()) {
                        previewTitle.text = "预览：${file.name}（请填写参数）"
                        setStyledText(previewOriginal, orig, emptyList())
                        setStyledText(previewConverted, "（请先填写主角名字或 A/B 名）", emptyList())
                    } else {
                        previewTitle.text = "预览：${file.name} | ${orig.length} 字符 | 改动 ${convRanges.size} 处"
                        setStyledText(previewOriginal, orig, origRanges)
                        setStyledText(previewConverted, conv, convRanges)
                    }
                } catch (e: Exception) {
                    previewTitle.text = "预览：${file.name}"
                    setStyledText(previewOriginal, "读取失败：${e.message}", emptyList())
                    setStyledText(previewConverted, "", emptyList())
                }
            }
        }
        previewWorker = worker
        worker.execute()
    }

    private fun setStyledText(pane: JTextPane, text: String, ranges: List<IntRange>) {
        val doc = DefaultStyledDocument()

        val normal = SimpleAttributeSet().apply {
            StyleConstants.setFontFamily(this, "Microsoft YaHei")
            StyleConstants.setFontSize(this, 13)
        }
        val highlight = SimpleAttributeSet().apply {
            StyleConstants.setFontFamily(this, "Microsoft YaHei")
            StyleConstants.setFontSize(this, 13)
            StyleConstants.setForeground(this, highlightColor)
        }

        if (text.isEmpty()) {
            pane.document = doc
            return
        }

        val sorted = ranges
            .filter { it.last >= 0 && it.first < text.length }
            .map { it.first.coerceIn(0, text.length)..it.last.coerceIn(0, text.length - 1) }
            .sortedBy { it.first }

        var pos = 0
        try {
            for (range in sorted) {
                val start = range.first
                val end = range.last + 1
                if (start > pos) {
                    doc.insertString(pos, text.substring(pos, start), normal)
                    pos = start
                }
                if (end > pos) {
                    doc.insertString(pos, text.substring(pos, end), highlight)
                    pos = end
                }
            }
            if (pos < text.length) {
                doc.insertString(pos, text.substring(pos), normal)
            }
        } catch (e: Exception) {
            doc.insertString(0, text, normal)
        }

        pane.document = doc
        pane.caretPosition = 0
    }

    // ==================== diff ====================

    private fun diffRanges(orig: String, conv: String): Pair<List<IntRange>, List<IntRange>> {
        val origRanges = mutableListOf<IntRange>()
        val convRanges = mutableListOf<IntRange>()
        var i = 0
        var j = 0
        val n = orig.length
        val m = conv.length

        while (i < n && j < m) {
            if (orig[i] == conv[j]) {
                i++; j++
            } else {
                val startI = i
                val startJ = j
                val sync = findSyncPoint(orig, conv, i, j, 30)
                if (sync != null) {
                    i = sync.first
                    j = sync.second
                    if (i > startI) origRanges.add(startI until i)
                    if (j > startJ) convRanges.add(startJ until j)
                } else {
                    origRanges.add(startI until n)
                    convRanges.add(startJ until m)
                    return Pair(origRanges, convRanges)
                }
            }
        }

        if (i < n && j >= m) origRanges.add(i until n)
        if (j < m && i >= n) convRanges.add(j until m)

        return Pair(origRanges, convRanges)
    }

    private fun findSyncPoint(orig: String, conv: String, i: Int, j: Int, maxSkip: Int): Pair<Int, Int>? {
        val n = orig.length
        val m = conv.length
        for (total in 1..maxSkip) {
            for (di in 0..total) {
                val dj = total - di
                if (i + di < n && j + dj < m && orig[i + di] == conv[j + dj]) {
                    return Pair(i + di, j + dj)
                }
            }
        }
        return null
    }

    // ==================== 工具方法 ====================

    private fun readLimited(file: File, enc: Charset, limit: Int): String {
        val sb = StringBuilder()
        file.bufferedReader(enc).useLines { lines ->
            for (line in lines) {
                if (sb.length >= limit) break
                sb.append(line).append('\n')
            }
        }
        return if (sb.length > limit) sb.substring(0, limit) else sb.toString()
    }

    private fun addFiles() {
        val chooser = JFileChooser()
        chooser.isMultiSelectionEnabled = true
        chooser.fileFilter = javax.swing.filechooser.FileNameExtensionFilter("TXT", "txt")
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFiles.forEach { f ->
                if (!files.contains(f)) {
                    files.add(f)
                    fileListModel.addElement(f.absolutePath)
                }
            }
        }
    }

    private fun addFolder() {
        val chooser = JFileChooser()
        chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            val dir = chooser.selectedFile
            dir.walkTopDown().filter { it.isFile && it.extension.equals("txt", true) }
                .forEach { f ->
                    if (!files.contains(f)) {
                        files.add(f)
                        fileListModel.addElement(f.absolutePath)
                    }
                }
        }
    }

    private fun clearFiles() {
        files.clear()
        fileListModel.clear()
        contentCache.clear()
        refreshPreview()
    }

    // ==================== 转换 ====================

    private fun start() {
        if (files.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请先添加 TXT 文件", "提示", JOptionPane.WARNING_MESSAGE)
            return
        }
        val outDir = outputDirField.text.trim()
        if (outDir.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请选择输出文件夹", "提示", JOptionPane.WARNING_MESSAGE)
            return
        }
        File(outDir).mkdirs()

        val tabIndex = notebook.selectedIndex
        val mode: String
        val suffix: String
        val names = namesField.text.split(Regex("[,，、;；\\s]+")).filter { it.isNotBlank() }
        val a = aNameField.text.trim()
        val b = bNameField.text.trim()

        if (tabIndex == 0) {
            if (names.isEmpty()) {
                JOptionPane.showMessageDialog(this, "请填写主角名字", "提示", JOptionPane.WARNING_MESSAGE)
                return
            }
            mode = "third_to_first"
            suffix = "_第一人称"
        } else {
            if (modeAB.isSelected) {
                if (a.isEmpty() || b.isEmpty()) {
                    JOptionPane.showMessageDialog(this, "请填写 A 和 B 的主角名", "提示", JOptionPane.WARNING_MESSAGE)
                    return
                }
                mode = "switch_ab"
                suffix = "_切换视角"
            } else {
                mode = "swap_he_me"
                suffix = "_人称互换"
            }
        }

        // 在 EDT 采集选项，避免后台线程直接读 Swing 组件
        val ep = enablePronoun.isSelected
        val rs = resetAtSentence.isSelected
        val ip = includePlural.isSelected

        startButton.isEnabled = false
        logArea.text = ""
        log("开始转换，共 ${files.size} 个文件...")

        val worker = Thread {
            try {
                for (file in files) {
                    try {
                        val enc = EncodingDetector.detect(file)
                        val text = file.readText(enc)

                        val result: ConvertResult = when (mode) {
                            "third_to_first" -> Converter.convertToFirst(
                                text, names, ep, rs, ip
                            )
                            "switch_ab" -> Converter.switchPerspective(text, a, b)
                            else -> Converter.swapHeMe(text)
                        }

                        val dst = File(outDir, "${file.nameWithoutExtension}$suffix.txt")
                        dst.writeText(result.text, Charsets.UTF_8)

                        val info = when (mode) {
                            "third_to_first" -> "名字 ${result.nameCount} | 代词 ${result.pronounCount}"
                            "switch_ab" -> "我→A ${result.nameCount} | B→我 ${result.pronounCount}"
                            else -> "互换 ${result.swapCount}"
                        }
                        log("[完成] ${file.name} | $info -> ${dst.name}")
                    } catch (e: Exception) {
                        log("[失败] ${file.name}: ${e.message}")
                    }
                }
                log("全部完成。")
            } finally {
                SwingUtilities.invokeLater { startButton.isEnabled = true }
            }
        }
        worker.isDaemon = true
        worker.start()
    }

    private fun log(msg: String) {
        SwingUtilities.invokeLater {
            logArea.append(msg + "\n")
            logArea.caretPosition = logArea.document.length
        }
    }
}
