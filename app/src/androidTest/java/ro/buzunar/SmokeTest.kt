package ro.buzunar

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class SmokeTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun waitFor(label:String){
        ui.waitUntil(15000){ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
    }
    private fun tap(label:String){
        waitFor(label)
        ui.onNodeWithText(label).performScrollTo().performClick()
    }
    private fun enter(n:String){
        waitFor("Amount in RON")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(n)
    }
    @Test fun createSpendRecreateAndReview(){
        tap("English")
        tap("Continue")
        enter("1000")
        tap("Save balance")
        waitFor("1,000.00 RON")
        ui.onNodeWithContentDescription("Add").performClick()
        enter("3,25")
        tap("Save transaction")
        waitFor("996.75 RON")
        ui.activityRule.scenario.recreate()
        waitFor("996.75 RON")
        ui.onNodeWithText("History").performClick()
        tap("Calendar")
        waitFor("Total  -3.25 RON")
        ui.onNodeWithText("Stats").performClick()
        tap("Full breakdown")
        waitFor("Closing balance   996.75 RON")
    }
}
