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
        waitFor("Available balance")
        ui.onNodeWithText("1,000.00 RON").assertDoesNotExist()
        ui.onNodeWithContentDescription("Show balances").assertExists()
        tap("Set weekly budget & payday")
        waitFor("Weekly budget (RON)")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("300")
        tap("Save")
        waitFor("Weekly budget")
        ui.onNodeWithText("Edit budget & payday").assertDoesNotExist()
        tap("Weekly budget")
        waitFor("Edit budget & payday")
        ui.onNodeWithText("Tap the eye to see amounts.").assertExists()
        ui.onNodeWithText("300.00 RON").assertDoesNotExist()
        tap("Weekly budget")
        ui.onNodeWithText("Edit budget & payday").assertDoesNotExist()
        ui.onNodeWithContentDescription("Add").performClick()
        enter("3,25")
        tap("Save transaction")
        waitFor("-3.25 RON")
        ui.activityRule.scenario.recreate()
        waitFor("-3.25 RON")
        ui.onNodeWithText("996.75 RON").assertDoesNotExist()
        ui.onNodeWithContentDescription("Show balances").assertExists()
        ui.onNodeWithText("History").performClick()
        ui.onNodeWithContentDescription("Collapse day").performClick()
        ui.onNodeWithContentDescription("Expand day").performClick()
        tap("Calendar")
        waitFor("Total  -3.25 RON")
        ui.onNodeWithText("Stats").performClick()
        tap("Full breakdown")
        waitFor("Closing balance")
        waitFor("996.75 RON")
        ui.onAllNodesWithText("••••").assertCountEquals(5)
    }
}
