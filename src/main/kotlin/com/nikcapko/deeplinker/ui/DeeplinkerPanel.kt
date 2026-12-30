package com.nikcapko.deeplinker.ui

import com.intellij.icons.AllIcons
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.fields.ExtendableTextComponent
import com.intellij.ui.components.fields.ExtendableTextField
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.IconUtil
import com.intellij.util.ui.JBUI
import com.nikcapko.deeplinker.adb.AdbDevice
import com.nikcapko.deeplinker.adb.AdbException
import com.nikcapko.deeplinker.adb.AdbService
import com.nikcapko.deeplinker.model.DeeplinkData
import com.nikcapko.deeplinker.model.FavoriteFolder
import com.nikcapko.deeplinker.model.FavoriteLink
import com.nikcapko.deeplinker.model.FavoriteNode
import com.nikcapko.deeplinker.settings.DeeplinkerSettings
import com.nikcapko.deeplinker.storage.DeeplinkRepository
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.DefaultListModel
import javax.swing.DropMode
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.Icon
import javax.swing.JTree
import javax.swing.SwingConstants
import javax.swing.TransferHandler
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeExpansionListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeCellRenderer
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath

class DeeplinkerPanel(private val project: Project) : JPanel(BorderLayout()), Disposable {
    private val repository = DeeplinkRepository.getInstance(project)
    private val settings = DeeplinkerSettings.getInstance()

    private val deviceCombo = JComboBox<AdbDevice>()
    private val refreshButton = JButton("Обновить")
    private val deeplinkField = ExtendableTextField()
    private val clearDeeplinkExtension = ExtendableTextComponent.Extension.create(
        AllIcons.Actions.Close,
        AllIcons.Actions.CloseHovered,
        "Очистить deeplink",
    ) { deeplinkField.text = "" }
    private val builderButton = JButton(AllIcons.General.GearPlain).apply {
        toolTipText = "Параметры ссылки"
    }
    private val linkBuilderPanel = JPanel()
    private val builderHostField = JBTextField()
    private val builderPathField = JBTextField()
    private val builderQueryPanel = JPanel()
    private val builderQueryScroll = JBScrollPane(builderQueryPanel).apply {
        border = null
        verticalScrollBarPolicy = javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
        horizontalScrollBarPolicy = javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
    }
    private val addQueryParamButton = JButton("Добавить параметр")
    private val queryRows = mutableListOf<QueryParamRow>()
    private var builderSchemePrefix = ""
    private var syncingBuilder = false
    private val launchButton = JButton(AllIcons.Actions.Execute).apply {
        toolTipText = "Запустить"
    }
    private val addFavoriteButton = JButton(AllIcons.Nodes.Favorite).apply {
        toolTipText = "В избранное"
    }
    private val updateLinkButton = JButton("Обновить").apply {
        toolTipText = "Обновить ссылку в избранном"
        isVisible = false
    }
    private val resetLinkButton = JButton("Сбросить").apply {
        toolTipText = "Вернуть ссылку из избранного"
        isVisible = false
    }
    private val statusLabel = JBLabel(" ")

    private val historyModel = DefaultListModel<String>()
    private val historyList = JBList(historyModel)
    private val clearHistoryButton = JButton("Очистить историю")

    private val favoritesRoot = DefaultMutableTreeNode("Избранное")
    private val favoritesModel = DefaultTreeModel(favoritesRoot)
    private val favoritesTree = Tree(favoritesModel)
    private val favoritesSearchField = ExtendableTextField().apply {
        emptyText.setText("Поиск по избранному")
    }
    private val clearSearchExtension = ExtendableTextComponent.Extension.create(
        AllIcons.Actions.Close,
        AllIcons.Actions.CloseHovered,
        "Очистить поиск",
    ) { favoritesSearchField.text = "" }
    private val newFolderButton = JButton("Новая папка")
    private val renameButton = JButton("Переименовать")
    private val deleteButton = JButton("Удалить")

    private var disposed = false
    private var rebuildingFavorites = false
    private var suppressRepositoryReload = false
    private var favoritesQuery = ""

    private val repositoryListener: () -> Unit = {
        if (!disposed) {
            if (ApplicationManager.getApplication().isDispatchThread) {
                if (!suppressRepositoryReload) reloadFromRepository()
            } else {
                ApplicationManager.getApplication().invokeLater {
                    if (!disposed && !suppressRepositoryReload) reloadFromRepository()
                }
            }
        }
    }

    init {
        border = JBUI.Borders.empty(10)
        add(buildTopPanel(), BorderLayout.NORTH)
        add(buildListsPanel(), BorderLayout.CENTER)
        add(statusLabel, BorderLayout.SOUTH)

        configureListeners()
        repository.addListener(repositoryListener)
        reloadFromRepository()
        refreshDevices(notify = false)
    }

    private fun buildTopPanel(): JPanel {
        val panel = JPanel()
        panel.layout = javax.swing.BoxLayout(panel, javax.swing.BoxLayout.Y_AXIS)

        val deviceRow = JPanel(BorderLayout(8, 0)).apply {
            add(JBLabel("Устройство:"), BorderLayout.WEST)
            add(deviceCombo, BorderLayout.CENTER)
            add(refreshButton, BorderLayout.EAST)
            alignmentX = Component.LEFT_ALIGNMENT
        }
        panel.add(deviceRow)
        panel.add(javax.swing.Box.createVerticalStrut(8))

        val inputRow = JPanel(BorderLayout(8, 0)).apply {
            add(JBLabel("Deeplink:"), BorderLayout.WEST)
            add(deeplinkField, BorderLayout.CENTER)
            val buttons = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                add(builderButton)
                add(launchButton)
                add(addFavoriteButton)
            }
            add(buttons, BorderLayout.EAST)
            alignmentX = Component.LEFT_ALIGNMENT
        }
        panel.add(inputRow)
        panel.add(javax.swing.Box.createVerticalStrut(8))
        panel.add(buildLinkBuilderPanel())
        panel.add(javax.swing.Box.createVerticalStrut(8))

        val actionsRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            add(updateLinkButton)
            add(resetLinkButton)
            alignmentX = Component.LEFT_ALIGNMENT
        }
        panel.add(actionsRow)
        panel.add(javax.swing.Box.createVerticalStrut(8))
        return panel
    }

    private fun buildLinkBuilderPanel(): JPanel = linkBuilderPanel.apply {
        layout = BorderLayout(0, 4)
        border = BorderFactory.createTitledBorder("Параметры ссылки")
        isVisible = false
        alignmentX = Component.LEFT_ALIGNMENT

        val hostRow = JPanel(BorderLayout(8, 0)).apply {
            add(JBLabel("Хост:"), BorderLayout.WEST)
            add(builderHostField, BorderLayout.CENTER)
        }
        val pathRow = JPanel(BorderLayout(8, 0)).apply {
            add(JBLabel("Путь:"), BorderLayout.WEST)
            add(builderPathField, BorderLayout.CENTER)
        }
        val paramsBlock = JPanel(BorderLayout(0, 4)).apply {
            builderQueryPanel.layout = javax.swing.BoxLayout(builderQueryPanel, javax.swing.BoxLayout.Y_AXIS)
            add(JBLabel("Query-параметры:"), BorderLayout.NORTH)
            add(builderQueryScroll, BorderLayout.CENTER)
            add(JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
                add(addQueryParamButton)
            }, BorderLayout.SOUTH)
        }
        val content = JPanel().apply {
            layout = javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS)
            add(hostRow)
            add(javax.swing.Box.createVerticalStrut(4))
            add(pathRow)
            add(javax.swing.Box.createVerticalStrut(4))
            add(paramsBlock)
        }
        add(content, BorderLayout.CENTER)
    }

    private fun buildListsPanel(): JPanel {
        historyList.apply {
            selectionMode = javax.swing.ListSelectionModel.SINGLE_SELECTION
            visibleRowCount = 8
            toolTipText = "Клик — подставить в поле, двойной клик — запустить"
        }
        val historyPanel = JPanel(BorderLayout(0, 8)).apply {
            border = JBUI.Borders.empty(8)
            add(JBScrollPane(historyList), BorderLayout.CENTER)
            add(clearHistoryButton, BorderLayout.SOUTH)
        }

        favoritesTree.apply {
            isRootVisible = false
            showsRootHandles = true
            cellRenderer = FavoritesRenderer()
            dragEnabled = true
            dropMode = DropMode.ON_OR_INSERT
            transferHandler = FavoritesTransferHandler()
            autoscrolls = true
            toolTipText = "Клик по ссылке — подставить в поле, двойной клик — запустить. Перетаскивание — изменить порядок или перенести в папку. Правый клик — действия."
        }
        val favoritesButtons = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            add(newFolderButton)
            add(renameButton)
            add(deleteButton)
        }
        val favoritesPanel = JPanel(BorderLayout(0, 8)).apply {
            border = JBUI.Borders.empty(8)
            add(favoritesSearchField, BorderLayout.NORTH)
            add(JBScrollPane(favoritesTree), BorderLayout.CENTER)
            add(favoritesButtons, BorderLayout.SOUTH)
        }

        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.emptyTop(4)
            val newLinkTabIndex = 2
            val tabs = JBTabbedPane().apply {
                addTab("Избранное", favoritesPanel)
                addTab("История", historyPanel)
                addTab("Новый диплинк", JPanel())
                setToolTipTextAt(newLinkTabIndex, "Очистить поле ввода")
                selectedIndex = 0
            }
            var lastTabIndex = 0
            var restoringTab = false
            tabs.addChangeListener {
                val selected = tabs.selectedIndex
                if (selected == newLinkTabIndex && !restoringTab) {
                    restoringTab = true
                    try {
                        deeplinkField.text = ""
                        favoritesTree.clearSelection()
                        tabs.selectedIndex = lastTabIndex
                    } finally {
                        restoringTab = false
                    }
                } else if (selected != newLinkTabIndex) {
                    lastTabIndex = selected
                }
            }
            add(tabs, BorderLayout.CENTER)
        }
    }

    private fun configureListeners() {
        refreshButton.addActionListener { refreshDevices(notify = true) }
        launchButton.addActionListener { launch(deeplinkField.text) }
        deeplinkField.addActionListener { launch(deeplinkField.text) }
        builderButton.addActionListener { toggleLinkBuilder() }
        addQueryParamButton.addActionListener {
            addQueryParamRow("", "")
            updateDeeplinkFromBuilder()
        }
        deeplinkField.document.addDocumentListener(onDocumentChange {
            updateClearExtension(deeplinkField, clearDeeplinkExtension)
            syncBuilderFromDeeplinkField()
            updateLinkActionState()
        })
        updateClearExtension(deeplinkField, clearDeeplinkExtension)
        val builderChange = onDocumentChange { updateDeeplinkFromBuilder() }
        builderHostField.document.addDocumentListener(builderChange)
        builderPathField.document.addDocumentListener(builderChange)
        addFavoriteButton.addActionListener { addToFavorites() }
        updateLinkButton.addActionListener { updateFavoriteLink() }
        resetLinkButton.addActionListener { resetLinkChanges() }

        clearHistoryButton.addActionListener { clearHistory() }
        historyList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                val index = historyList.locationToIndex(e.point)
                if (index < 0) return
                val bounds = historyList.getCellBounds(index, index) ?: return
                if (!bounds.contains(e.point)) return
                val link = historyModel.getElementAt(index)
                deeplinkField.text = link
                if (e.clickCount >= 2) launch(link)
            }
        })

        favoritesSearchField.document.addDocumentListener(onDocumentChange {
            applyFavoritesSearch()
            updateClearExtension(favoritesSearchField, clearSearchExtension)
        })
        newFolderButton.addActionListener { createFolder() }
        renameButton.addActionListener { renameSelected() }
        deleteButton.addActionListener { deleteSelected() }
        favoritesTree.addTreeSelectionListener {
            val value = selectedFavoriteNode()?.userObject
            if (value is FavoriteLink) deeplinkField.text = value.deeplink
            updateButtons()
        }

        favoritesTree.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) = maybeShowPopup(e)
            override fun mouseReleased(e: MouseEvent) = maybeShowPopup(e)

            override fun mouseClicked(e: MouseEvent) {
                if (!javax.swing.SwingUtilities.isLeftMouseButton(e)) return
                val path = favoritesTree.getPathForLocation(e.x, e.y) ?: return
                val node = path.lastPathComponent as? DefaultMutableTreeNode ?: return
                when (val value = node.userObject) {
                    is FavoriteLink -> {
                        deeplinkField.text = value.deeplink
                        if (e.clickCount >= 2) launch(value.deeplink)
                    }

                    is FavoriteFolder -> Unit
                }
            }
        })

        favoritesTree.addTreeExpansionListener(object : TreeExpansionListener {
            override fun treeExpanded(event: TreeExpansionEvent) = onExpansionChanged(event)
            override fun treeCollapsed(event: TreeExpansionEvent) = onExpansionChanged(event)
        })
    }

    private fun maybeShowPopup(e: MouseEvent) {
        if (!e.isPopupTrigger) return
        val path = favoritesTree.getPathForLocation(e.x, e.y)
        if (path != null) favoritesTree.selectionPath = path
        showFavoritesMenu(path, e.x, e.y)
    }

    private fun showFavoritesMenu(path: TreePath?, x: Int, y: Int) {
        val menu = JPopupMenu()
        val node = path?.lastPathComponent as? DefaultMutableTreeNode
        val value = node?.userObject
        if (value is FavoriteLink) {
            menu.add("Запустить").addActionListener {
                deeplinkField.text = value.deeplink
                launch(value.deeplink)
            }
            if (!isFavoritesFiltering()) menu.addSeparator()
        }
        if (!isFavoritesFiltering()) {
            if (value is FavoriteNode) {
                menu.add("Переименовать").addActionListener { renameSelected() }
                menu.add("Удалить").addActionListener { deleteSelected() }
            }
            if (value == null || value is String) {
                menu.add("Новая папка").addActionListener { createFolder() }
            }
        }
        menu.show(favoritesTree, x, y)
    }

    private fun onExpansionChanged(event: TreeExpansionEvent) {
        if (rebuildingFavorites || isFavoritesFiltering()) return
        val node = event.path.lastPathComponent as? DefaultMutableTreeNode ?: return
        if (node.userObject is FavoriteFolder) persistFavorites()
    }

    private fun isFavoritesFiltering(): Boolean = favoritesQuery.isNotEmpty()

    private fun updateClearExtension(field: ExtendableTextField, extension: ExtendableTextComponent.Extension) {
        val hasText = field.text.isNotEmpty()
        val visible = extension in field.extensions
        if (hasText == visible) return
        if (hasText) {
            field.addExtension(extension)
        } else {
            field.removeExtension(extension)
        }
        field.revalidate()
        field.repaint()
    }

    private fun applyFavoritesSearch() {
        val query = favoritesSearchField.text.trim()
        if (query == favoritesQuery) return
        favoritesQuery = query
        rebuildFavorites(repository.getData())
    }

    private fun reloadFromRepository() {
        val data = repository.getData()
        historyModel.clear()
        data.history.forEach { historyModel.addElement(it) }
        rebuildFavorites(data)
        updateButtons()
    }

    private fun rebuildFavorites(data: DeeplinkData) {
        val filtering = isFavoritesFiltering()
        rebuildingFavorites = true
        try {
            favoritesRoot.removeAllChildren()
            FavoritesFilter.filter(data.favorites, favoritesQuery).forEach { node -> favoritesRoot.add(buildTreeNode(node)) }
            favoritesModel.reload()
            if (filtering) expandAllFolders(favoritesRoot) else expandSavedFolders(favoritesRoot)
        } finally {
            rebuildingFavorites = false
        }
        favoritesTree.dragEnabled = !filtering
        updateButtons()
    }

    private fun expandAllFolders(parent: DefaultMutableTreeNode) {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index) as DefaultMutableTreeNode
            if (child.userObject is FavoriteFolder) {
                favoritesTree.expandPath(TreePath(child.path))
                expandAllFolders(child)
            }
        }
    }

    private fun buildTreeNode(node: FavoriteNode): DefaultMutableTreeNode {
        val treeNode = DefaultMutableTreeNode(node)
        if (node is FavoriteFolder) {
            node.children.forEach { child -> treeNode.add(buildTreeNode(child)) }
        }
        return treeNode
    }

    private fun expandSavedFolders(parent: DefaultMutableTreeNode) {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index) as DefaultMutableTreeNode
            val value = child.userObject
            if (value is FavoriteFolder && value.expanded) {
                favoritesTree.expandPath(TreePath(child.path))
            }
            expandSavedFolders(child)
        }
    }

    private fun updateButtons() {
        val filtering = isFavoritesFiltering()
        val selected = selectedFavoriteNode()
        newFolderButton.isEnabled = !filtering
        renameButton.isEnabled = !filtering && selected != null
        deleteButton.isEnabled = !filtering && selected != null
        clearHistoryButton.isEnabled = historyModel.size() > 0
        updateLinkActionState()
    }

    private fun updateLinkActionState() {
        val link = if (isFavoritesFiltering()) null else selectedFavoriteLinkNode()?.userObject as? FavoriteLink
        val currentText = deeplinkField.text
        val newDeeplink = currentText.trim()
        val changed = link != null && currentText != link.deeplink
        val canUpdate = link != null && newDeeplink.isNotEmpty() && newDeeplink != link.deeplink
        var visibilityChanged = false
        if (updateLinkButton.isVisible != canUpdate) {
            updateLinkButton.isVisible = canUpdate
            visibilityChanged = true
        }
        if (resetLinkButton.isVisible != changed) {
            resetLinkButton.isVisible = changed
            visibilityChanged = true
        }
        if (visibilityChanged) {
            updateLinkButton.parent?.let {
                it.revalidate()
                it.repaint()
            }
        }
    }

    private fun resetLinkChanges() {
        val link = selectedFavoriteLinkNode()?.userObject as? FavoriteLink ?: return
        deeplinkField.text = link.deeplink
    }

    private fun updateFavoriteLink() {
        if (isFavoritesFiltering()) return
        val node = selectedFavoriteLinkNode() ?: return
        val link = node.userObject as? FavoriteLink ?: return
        val newDeeplink = deeplinkField.text.trim()
        if (newDeeplink.isEmpty()) {
            Messages.showWarningDialog(project, "Введите deeplink", "Deeplinker")
            return
        }
        if (newDeeplink == link.deeplink) {
            updateButtons()
            return
        }
        node.userObject = link.copy(deeplink = newDeeplink)
        favoritesModel.nodeChanged(node)
        persistFavorites()
    }

    private fun selectedFavoriteNode(): DefaultMutableTreeNode? {
        val path = favoritesTree.selectionPath ?: return null
        val node = path.lastPathComponent as? DefaultMutableTreeNode ?: return null
        return node.takeIf { it.userObject is FavoriteNode }
    }

    private fun selectedFavoriteLinkNode(): DefaultMutableTreeNode? {
        val path = favoritesTree.selectionPath ?: return null
        val node = path.lastPathComponent as? DefaultMutableTreeNode ?: return null
        return node.takeIf { it.userObject is FavoriteLink }
    }

    private fun collectFavorites(): List<FavoriteNode> {
        val result = mutableListOf<FavoriteNode>()
        for (index in 0 until favoritesRoot.childCount) {
            val node = favoritesRoot.getChildAt(index) as DefaultMutableTreeNode
            result.add(toFavorite(node))
        }
        return result
    }

    private fun toFavorite(node: DefaultMutableTreeNode): FavoriteNode = when (val value = node.userObject) {
        is FavoriteLink -> value.copy()
        is FavoriteFolder -> {
            val children = mutableListOf<FavoriteNode>()
            for (index in 0 until node.childCount) {
                val child = node.getChildAt(index) as DefaultMutableTreeNode
                (child.userObject as? FavoriteNode)?.let { children.add(toFavorite(child)) }
            }
            val expanded = favoritesTree.isExpanded(TreePath(node.path)) || node.childCount == 0
            value.copy(expanded = expanded, children = children)
        }

        else -> throw IllegalStateException("Неизвестный узел избранного")
    }

    private fun persistFavorites() {
        if (isFavoritesFiltering()) return
        suppressRepositoryReload = true
        try {
            repository.replaceFavorites(collectFavorites())
        } catch (e: Exception) {
            notify(NotificationType.ERROR, "Ошибка сохранения", e.message ?: "Не удалось сохранить избранное")
            reloadFromRepository()
        } finally {
            suppressRepositoryReload = false
        }
        updateButtons()
    }

    private fun moveFavorite(source: DefaultMutableTreeNode, target: FavoritesDropTarget): Boolean {
        val expandedFolders = mutableListOf<DefaultMutableTreeNode>()
        collectExpandedFolders(favoritesRoot, expandedFolders)

        rebuildingFavorites = true
        try {
            favoritesModel.removeNodeFromParent(source)
            val index = target.index.coerceIn(0, target.parent.childCount)
            favoritesModel.insertNodeInto(source, target.parent, index)
            expandedFolders.forEach { folder ->
                if (favoritesRoot.isNodeDescendant(folder)) {
                    favoritesTree.expandPath(TreePath(folder.path))
                }
            }
            favoritesTree.scrollPathToVisible(TreePath(source.path))
            favoritesTree.clearSelection()
        } finally {
            rebuildingFavorites = false
        }
        persistFavorites()
        return true
    }

    private fun collectExpandedFolders(parent: DefaultMutableTreeNode, result: MutableList<DefaultMutableTreeNode>) {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index) as DefaultMutableTreeNode
            if (child.userObject is FavoriteFolder) {
                if (favoritesTree.isExpanded(TreePath(child.path))) result.add(child)
                collectExpandedFolders(child, result)
            }
        }
    }

    private inner class FavoritesTransferHandler : TransferHandler() {
        override fun getSourceActions(c: JComponent?): Int = MOVE

        override fun createTransferable(c: JComponent?): Transferable? {
            val node = selectedFavoriteNode() ?: return null
            return FavoritesTransferable(node)
        }

        override fun canImport(support: TransferSupport): Boolean {
            if (isFavoritesFiltering()) return false
            if (!support.isDrop || !support.isDataFlavorSupported(NODE_FLAVOR)) return false
            val source = draggedNode(support) ?: return false
            val location = support.dropLocation as? JTree.DropLocation ?: return false
            val target = FavoritesDropRules.resolve(source, favoritesRoot, location.path, location.childIndex) ?: return false
            support.dropAction = MOVE
            return target.parent.userObject is FavoriteFolder || target.parent === favoritesRoot
        }

        override fun importData(support: TransferSupport): Boolean {
            val source = draggedNode(support) ?: return false
            val location = support.dropLocation as? JTree.DropLocation ?: return false
            val target = FavoritesDropRules.resolve(source, favoritesRoot, location.path, location.childIndex) ?: return false
            return moveFavorite(source, target)
        }

        private fun draggedNode(support: TransferSupport): DefaultMutableTreeNode? =
            try {
                support.transferable.getTransferData(NODE_FLAVOR) as? DefaultMutableTreeNode
            } catch (_: UnsupportedFlavorException) {
                null
            } catch (_: Exception) {
                null
            }
    }

    private class FavoritesTransferable(private val node: DefaultMutableTreeNode) : Transferable {
        override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(NODE_FLAVOR)

        override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == NODE_FLAVOR

        override fun getTransferData(flavor: DataFlavor): Any {
            if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
            return node
        }
    }

    companion object {
        private val NODE_FLAVOR = DataFlavor(
            DataFlavor.javaJVMLocalObjectMimeType + ";class=" + DefaultMutableTreeNode::class.java.name
        )
    }

    private fun onDocumentChange(action: () -> Unit): DocumentListener = object : DocumentListener {
        override fun insertUpdate(e: DocumentEvent) = action()
        override fun removeUpdate(e: DocumentEvent) = action()
        override fun changedUpdate(e: DocumentEvent) = action()
    }

    private fun toggleLinkBuilder() {
        if (linkBuilderPanel.isVisible) {
            linkBuilderPanel.isVisible = false
            builderButton.toolTipText = "Параметры ссылки"
        } else {
            populateBuilderFromField()
            linkBuilderPanel.isVisible = true
            builderButton.toolTipText = "Скрыть параметры ссылки"
        }
        linkBuilderPanel.revalidate()
        linkBuilderPanel.repaint()
        revalidate()
        repaint()
    }

    private fun syncBuilderFromDeeplinkField() {
        if (syncingBuilder || !linkBuilderPanel.isVisible) return
        populateBuilderFromField()
    }

    private fun populateBuilderFromField() {
        val parsed = parseDeeplink(deeplinkField.text)
        syncingBuilder = true
        try {
            builderSchemePrefix = parsed.schemePrefix
            builderHostField.text = parsed.host
            builderPathField.text = parsed.path
            queryRows.clear()
            builderQueryPanel.removeAll()
            parsed.params.forEach { (key, value) -> addQueryParamRow(key, value) }
            builderQueryPanel.revalidate()
            builderQueryPanel.repaint()
            updateQueryScrollHeight()
        } finally {
            syncingBuilder = false
        }
    }

    private fun addQueryParamRow(key: String, value: String) {
        val keyField = JBTextField(key, 10)
        val valueField = JBTextField(value)
        val removeButton = JButton("×").apply {
            toolTipText = "Удалить параметр"
        }
        val rowPanel = JPanel(BorderLayout(4, 2)).apply {
            add(keyField, BorderLayout.WEST)
            add(valueField, BorderLayout.CENTER)
            add(removeButton, BorderLayout.EAST)
            alignmentX = Component.LEFT_ALIGNMENT
        }
        val listener = onDocumentChange { updateDeeplinkFromBuilder() }
        keyField.document.addDocumentListener(listener)
        valueField.document.addDocumentListener(listener)
        val row = QueryParamRow(keyField, valueField, rowPanel)
        removeButton.addActionListener {
            queryRows.remove(row)
            builderQueryPanel.remove(rowPanel)
            builderQueryPanel.revalidate()
            builderQueryPanel.repaint()
            updateQueryScrollHeight()
            updateDeeplinkFromBuilder()
        }
        queryRows.add(row)
        builderQueryPanel.add(rowPanel)
        builderQueryPanel.revalidate()
        builderQueryPanel.repaint()
        updateQueryScrollHeight()
    }

    private fun updateQueryScrollHeight() {
        val height = if (queryRows.isEmpty()) 0 else builderQueryPanel.preferredSize.height.coerceAtMost(100)
        builderQueryScroll.preferredSize = Dimension(200, height)
        builderQueryScroll.revalidate()
        builderQueryScroll.repaint()
    }

    private fun updateDeeplinkFromBuilder() {
        if (syncingBuilder) return
        syncingBuilder = true
        try {
            deeplinkField.text = buildDeeplinkFromBuilder()
        } finally {
            syncingBuilder = false
        }
    }

    private fun buildDeeplinkFromBuilder(): String {
        val host = builderHostField.text.trim()
        val rawPath = builderPathField.text.trim()
        val path = when {
            rawPath.isEmpty() -> ""
            rawPath.startsWith("/") -> rawPath
            else -> "/$rawPath"
        }
        val query = queryRows.mapNotNull { row ->
            val key = row.keyField.text.trim()
            if (key.isEmpty()) null else "$key=${row.valueField.text}"
        }.joinToString("&")
        val base = builderSchemePrefix + host + path
        return if (query.isEmpty()) base else "$base?$query"
    }

    private fun parseDeeplink(text: String): ParsedDeeplink {
        val schemeEnd = text.indexOf("://")
        val schemePrefix = if (schemeEnd >= 0) text.substring(0, schemeEnd + 3) else ""
        val restWithQuery = if (schemeEnd >= 0) text.substring(schemeEnd + 3) else text
        val queryIndex = restWithQuery.indexOf('?')
        val beforeQuery = if (queryIndex >= 0) restWithQuery.substring(0, queryIndex) else restWithQuery
        val queryText = if (queryIndex >= 0) restWithQuery.substring(queryIndex + 1) else ""
        val slashIndex = beforeQuery.indexOf('/')
        val host = if (slashIndex >= 0) beforeQuery.substring(0, slashIndex) else beforeQuery
        val path = if (slashIndex >= 0) beforeQuery.substring(slashIndex) else ""
        val params = if (queryText.isEmpty()) {
            emptyList()
        } else {
            queryText.split('&')
                .filter { it.isNotEmpty() }
                .map { part ->
                    val equalsIndex = part.indexOf('=')
                    if (equalsIndex >= 0) {
                        part.substring(0, equalsIndex) to part.substring(equalsIndex + 1)
                    } else {
                        part to ""
                    }
                }
        }
        return ParsedDeeplink(schemePrefix, host, path, params)
    }

    private data class QueryParamRow(
        val keyField: JBTextField,
        val valueField: JBTextField,
        val panel: JPanel,
    )

    private data class ParsedDeeplink(
        val schemePrefix: String,
        val host: String,
        val path: String,
        val params: List<Pair<String, String>>,
    )

    private fun addToFavorites() {
        val deeplink = deeplinkField.text.trim()
        if (deeplink.isEmpty()) {
            Messages.showWarningDialog(project, "Введите deeplink", "Deeplinker")
            return
        }
        val name = Messages.showInputDialog(project, "Введите название:", "В избранное", null)
            ?.trim().orEmpty()
        if (name.isEmpty()) return
        if (isFavoritesFiltering()) favoritesSearchField.text = ""

        val treeNode = DefaultMutableTreeNode(FavoriteLink(name, deeplink))
        favoritesModel.insertNodeInto(treeNode, favoritesRoot, favoritesRoot.childCount)
        favoritesTree.scrollPathToVisible(TreePath(treeNode.path))
        favoritesTree.clearSelection()
        persistFavorites()
    }

    private fun createFolder() {
        if (isFavoritesFiltering()) return
        val name = Messages.showInputDialog(project, "Название папки:", "Новая папка", null)
            ?.trim().orEmpty()
        if (name.isEmpty()) return

        val treeNode = DefaultMutableTreeNode(FavoriteFolder(name, expanded = true))
        var insertIndex = 0
        while (insertIndex < favoritesRoot.childCount) {
            val child = favoritesRoot.getChildAt(insertIndex) as DefaultMutableTreeNode
            if (child.userObject !is FavoriteFolder) break
            insertIndex++
        }
        favoritesModel.insertNodeInto(treeNode, favoritesRoot, insertIndex)
        favoritesTree.expandPath(TreePath(treeNode.path))
        favoritesTree.scrollPathToVisible(TreePath(treeNode.path))
        favoritesTree.clearSelection()
        persistFavorites()
    }

    private fun renameSelected() {
        if (isFavoritesFiltering()) return
        val node = selectedFavoriteNode() ?: return
        val value = node.userObject as FavoriteNode
        val newName = Messages.showInputDialog(project, "Новое название:", "Переименовать", null, value.name, null)
            ?.trim().orEmpty()
        if (newName.isEmpty() || newName == value.name) return

        node.userObject = when (value) {
            is FavoriteLink -> value.copy(name = newName)
            is FavoriteFolder -> value.copy(name = newName)
        }
        favoritesModel.nodeChanged(node)
        favoritesTree.clearSelection()
        persistFavorites()
    }

    private fun deleteSelected() {
        if (isFavoritesFiltering()) return
        val node = selectedFavoriteNode() ?: return
        val value = node.userObject as FavoriteNode
        val message = when (value) {
            is FavoriteFolder -> {
                val count = node.childCount
                if (count > 0) "Удалить папку «${value.name}» вместе со ссылками внутри ($count)?" else "Удалить папку «${value.name}»?"
            }

            is FavoriteLink -> "Удалить избранное «${value.name}»?"
        }
        val answer = Messages.showYesNoDialog(project, message, "Удалить", Messages.getQuestionIcon())
        if (answer != Messages.YES) return

        favoritesModel.removeNodeFromParent(node)
        favoritesTree.clearSelection()
        persistFavorites()
    }

    private fun clearHistory() {
        if (historyModel.isEmpty()) return
        val answer = Messages.showYesNoDialog(
            project,
            "Вы уверены, что хотите очистить историю?",
            "Очистить историю",
            Messages.getQuestionIcon(),
        )
        if (answer != Messages.YES) return
        runCatching { repository.clearHistory() }.onFailure {
            notify(NotificationType.ERROR, "Ошибка сохранения", it.message ?: "Не удалось сохранить историю")
        }
    }

    private fun launch(rawDeeplink: String) {
        val deeplink = rawDeeplink.trim()
        if (deeplink.isEmpty()) {
            Messages.showWarningDialog(project, "Введите deeplink", "Deeplinker")
            return
        }
        val adb = AdbService.resolveAdb(settings.state.adbPath)
        if (adb == null) {
            notify(
                NotificationType.ERROR,
                "ADB не найден",
                "Установите Android platform-tools или укажите путь к adb в Settings → Tools → Deeplinker.",
            )
            statusLabel.text = "ADB не найден"
            return
        }
        val device = deviceCombo.selectedItem as? AdbDevice
        if (device == null) {
            notify(NotificationType.WARNING, "Устройство не выбрано", "Подключите устройство и нажмите «Обновить».")
            statusLabel.text = "Нет подключённых устройств"
            return
        }

        launchButton.isEnabled = false
        statusLabel.text = "Запуск на ${device.serial}…"
        ApplicationManager.getApplication().executeOnPooledThread {
            var error: String? = null
            try {
                AdbService.launch(adb, device.serial, deeplink)
            } catch (e: AdbException) {
                error = e.message
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
            ApplicationManager.getApplication().invokeLater {
                if (disposed) return@invokeLater
                launchButton.isEnabled = true
                if (error == null) {
                    statusLabel.text = "Запущено на ${device.serial}"
                    try {
                        repository.addHistory(deeplink)
                    } catch (e: Exception) {
                        notify(NotificationType.ERROR, "Ошибка сохранения", e.message ?: "Не удалось сохранить историю")
                    }
                } else {
                    statusLabel.text = "Ошибка ADB"
                    notify(NotificationType.ERROR, "Ошибка ADB", error)
                }
            }
        }
    }

    private fun refreshDevices(notify: Boolean) {
        val adb = AdbService.resolveAdb(settings.state.adbPath)
        if (adb == null) {
            deviceCombo.removeAllItems()
            statusLabel.text = "ADB не найден"
            if (notify) {
                notify(
                    NotificationType.ERROR,
                    "ADB не найден",
                    "Установите Android platform-tools или укажите путь к adb в Settings → Tools → Deeplinker.",
                )
            }
            return
        }
        val previouslySelected = (deviceCombo.selectedItem as? AdbDevice)?.serial
        refreshButton.isEnabled = false
        statusLabel.text = "Обновление списка устройств…"
        ApplicationManager.getApplication().executeOnPooledThread {
            val result = runCatching { AdbService.listDevices(adb) }
            ApplicationManager.getApplication().invokeLater {
                if (disposed) return@invokeLater
                refreshButton.isEnabled = true
                result.onSuccess { devices ->
                    deviceCombo.removeAllItems()
                    devices.forEach { deviceCombo.addItem(it) }
                    if (previouslySelected != null) {
                        for (index in 0 until deviceCombo.itemCount) {
                            if (deviceCombo.getItemAt(index).serial == previouslySelected) {
                                deviceCombo.selectedIndex = index
                                break
                            }
                        }
                    }
                    statusLabel.text = if (devices.isEmpty()) "Подключённых устройств нет" else "Устройств: ${devices.size}"
                }.onFailure { error ->
                    statusLabel.text = "Ошибка ADB"
                    if (notify) {
                        notify(NotificationType.ERROR, "Ошибка ADB", error.message ?: "Не удалось получить список устройств")
                    }
                }
            }
        }
    }

    private fun notify(type: NotificationType, title: String, content: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Deeplinker")
            .createNotification(title, content, type)
            .notify(project)
    }

    override fun dispose() {
        disposed = true
        repository.removeListener(repositoryListener)
    }

    private class FavoritesRenderer : DefaultTreeCellRenderer() {
        private var linkIconColor: Color? = null
        private var linkIcon: Icon? = null

        private fun coloredWebIcon(): Icon {
            val color = JBUI.CurrentTheme.Link.Foreground.ENABLED
            if (linkIcon == null || linkIconColor != color) {
                linkIcon = IconUtil.colorize(AllIcons.General.Web, color)
                linkIconColor = color
            }
            return linkIcon!!
        }

        override fun getTreeCellRendererComponent(
            tree: JTree?,
            value: Any?,
            sel: Boolean,
            expanded: Boolean,
            leaf: Boolean,
            row: Int,
            hasFocus: Boolean,
        ): Component {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus)
            backgroundNonSelectionColor = tree?.background ?: background
            val userObject = (value as? DefaultMutableTreeNode)?.userObject
            when (userObject) {
                is FavoriteFolder -> {
                    text = userObject.name
                    icon = AllIcons.Nodes.Folder
                    toolTipText = userObject.name
                }

                is FavoriteLink -> {
                    text = "${userObject.name}  →  ${userObject.deeplink}"
                    icon = coloredWebIcon()
                    toolTipText = userObject.deeplink
                }

                else -> {
                    text = userObject?.toString().orEmpty()
                    icon = null
                    toolTipText = null
                }
            }
            horizontalAlignment = SwingConstants.LEFT
            return this
        }
    }
}
