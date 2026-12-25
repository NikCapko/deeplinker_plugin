package com.nikcapko.deeplinker.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

@Service(Service.Level.APP)
@State(
    name = "DeeplinkerSettings",
    storages = [Storage("deeplinker.xml")],
)
class DeeplinkerSettings : PersistentStateComponent<DeeplinkerSettings.State> {

    class State(
        var adbPath: String = "",
    )

    private var state = State()

    override fun getState(): State = state

    override fun loadState(state: State) {
        this.state = state
    }

    companion object {
        fun getInstance(): DeeplinkerSettings =
            ApplicationManager.getApplication().getService(DeeplinkerSettings::class.java)
    }
}
