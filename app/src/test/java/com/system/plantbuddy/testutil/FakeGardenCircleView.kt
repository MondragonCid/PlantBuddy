package com.system.plantbuddy.testutil

import com.system.plantbuddy.feature.circles.GardenCircleContract
import com.system.plantbuddy.feature.circles.GardenCircleNotice
import com.system.plantbuddy.feature.circles.GardenCircleUiState

class FakeGardenCircleView : GardenCircleContract.View {
    var lastState: GardenCircleUiState? = null
    val notices = mutableListOf<Pair<GardenCircleNotice, String>>()
    val errors = mutableListOf<String>()
    var clearComposerCount = 0
    var scrollBottomCount = 0
    var closed = false
    var navigatedToLogin = false

    override fun render(state: GardenCircleUiState) {
        lastState = state
    }

    override fun showNotice(notice: GardenCircleNotice, detail: String) {
        notices.add(notice to detail)
    }

    override fun showError(message: String) {
        errors.add(message)
    }

    override fun navigateToLogin() {
        navigatedToLogin = true
    }

    override fun closeScreen() {
        closed = true
    }

    override fun clearChatComposerInput() {
        clearComposerCount += 1
    }

    override fun scrollChatToBottom() {
        scrollBottomCount += 1
    }
}
