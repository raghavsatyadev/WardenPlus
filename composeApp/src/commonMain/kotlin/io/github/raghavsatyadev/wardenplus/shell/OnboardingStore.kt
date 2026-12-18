package io.github.raghavsatyadev.wardenplus.shell

import com.russhwolf.settings.Settings
import io.github.raghavsatyadev.appkit.onboarding.OnboardingAnswers
import io.github.raghavsatyadev.appkit.onboarding.OnboardingPreferences
import io.github.raghavsatyadev.appkit.onboarding.OnboardingSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Onboarding completion and, on desktop, the chosen phone build, stored outside the engine's `AppConfig` so
 * completing or replaying onboarding never wakes the 24/7 monitor service.
 *
 * Read synchronously on launch so the first frame already routes to Onboarding or Home without
 * flashing.
 */
class OnboardingStore(private val settings: Settings = Settings()) : OnboardingPreferences {
  private val _completed = MutableStateFlow(settings.getBoolean(KEY_COMPLETED, false))
  val completed: StateFlow<Boolean> = _completed.asStateFlow()

  private val _primaryGoalId = MutableStateFlow(settings.getStringOrNull(KEY_GOAL))
  val primaryGoalId: StateFlow<String?> = _primaryGoalId.asStateFlow()

  fun markCompleted(goalId: String? = _primaryGoalId.value) {
    settings.putBoolean(KEY_COMPLETED, true)
    if (goalId != null) {
      settings.putString(KEY_GOAL, goalId)
      _primaryGoalId.value = goalId
    }
    _completed.value = true
  }

  fun markIncomplete() {
    settings.putBoolean(KEY_COMPLETED, false)
    _completed.value = false
  }

  override suspend fun readSummary(): OnboardingSummary =
    OnboardingSummary(
      hasCompletedOnboarding = _completed.value,
      primaryGoalId = _primaryGoalId.value,
      answers =
        _primaryGoalId.value?.let { OnboardingAnswers().withOption(GOAL_STEP_ID, it) }
          ?: OnboardingAnswers(),
    )

  override suspend fun saveSummary(summary: OnboardingSummary) {
    settings.putBoolean(KEY_COMPLETED, summary.hasCompletedOnboarding)
    val goal = summary.primaryGoalId
    if (goal != null) {
      settings.putString(KEY_GOAL, goal)
    } else {
      settings.remove(KEY_GOAL)
    }
    _primaryGoalId.value = goal
    _completed.value = summary.hasCompletedOnboarding
  }

  override suspend fun resetOnboarding() {
    settings.putBoolean(KEY_COMPLETED, false)
    _completed.value = false
  }

  companion object {
    const val GOAL_STEP_ID = "setup_path"
    private const val KEY_COMPLETED = "onboarding_completed"
    private const val KEY_GOAL = "onboarding_goal_id"
  }
}
