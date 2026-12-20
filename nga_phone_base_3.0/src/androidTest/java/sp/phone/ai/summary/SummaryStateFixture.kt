package sp.phone.ai.summary

object SummaryStateFixture {
    fun state(
        status: SummaryController.Status,
        answer: String,
        reasoning: String,
        errorMessage: String,
    ) = SummaryController.State(status, answer, reasoning, errorMessage)
}
