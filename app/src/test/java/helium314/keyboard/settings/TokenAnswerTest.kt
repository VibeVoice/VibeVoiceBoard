// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class TokenAnswerTest {
    private fun answer(body: String) = tokenAnswer(JSONObject(body))

    @Test
    fun protocolAnswers() {
        assertEquals(TokenAnswer.Linked("k"), answer("""{"api_key":"k"}"""))
        assertEquals(TokenAnswer.Wait, answer("""{"error":"authorization_pending"}"""))
        assertEquals(TokenAnswer.SlowDown, answer("""{"error":"slow_down"}"""))
        assertEquals(TokenAnswer.Refused("access_denied"), answer("""{"error":"access_denied"}"""))
        assertEquals(TokenAnswer.Wait, tokenAnswer(null))
    }

    @Test
    fun jsonWithoutAnErrorCodeDoesNotEndThePairing() {
        assertEquals(TokenAnswer.Wait, answer("""{"detail":"Too Many Requests"}"""))
        assertEquals(TokenAnswer.Wait, answer("{}"))
    }
}
