package com.nikcapko.deeplinker.settings

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.FormBuilder
import javax.swing.JComponent
import javax.swing.JPanel

class DeeplinkerConfigurable : SearchableConfigurable {
    private var panel: JPanel? = null
    private var adbField: TextFieldWithBrowseButton? = null

    override fun getId(): String = "deeplinker.settings"

    override fun getDisplayName(): String = "Deeplinker"

    override fun createComponent(): JComponent {
        val field = TextFieldWithBrowseButton()
        field.addBrowseFolderListener(
            "Путь к ADB",
            "Выберите исполняемый файл adb (platform-tools)",
            null,
            FileChooserDescriptorFactory.createSingleFileDescriptor(),
        )
        adbField = field
        panel = FormBuilder.createFormBuilder()
            .addLabeledComponent("Путь к ADB:", field)
            .addComponentToRightColumn(
                JBLabel("Оставьте пустым для автопоиска: ANDROID_HOME, ANDROID_SDK_ROOT, PATH, стандартные пути.")
            )
            .addComponentFillVertically(JPanel(), 0)
            .panel
        reset()
        return panel!!
    }

    override fun isModified(): Boolean {
        return adbField?.text?.trim().orEmpty() != DeeplinkerSettings.getInstance().state.adbPath
    }

    override fun apply() {
        DeeplinkerSettings.getInstance().state.adbPath = adbField?.text?.trim().orEmpty()
    }

    override fun reset() {
        adbField?.text = DeeplinkerSettings.getInstance().state.adbPath
    }

    override fun disposeUIResources() {
        panel = null
        adbField = null
    }
}
