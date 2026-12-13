package com.aura.aura_ui.agent.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Call Control (v18) parser phrases: Hinglish, English and Devanagari
 * answer/hang-up commands — and proof they do not steal "call <name>".
 */
class CallControlCommandTest {

    private fun plan(utterance: String): List<CommandStep> =
        (NaturalCommandParser.parse(utterance) as CommandParse.Plan).steps

    @Test
    fun `answer phrases claim answer call`() {
        val phrases = listOf(
            "call uthao",
            "phone uthao",
            "call utha lo",
            "call receive karo",
            "answer the call",
            "pick up the call",
            "mujhe call uthao",
            "please call uthao",
            "कॉल उठाओ",
            "फ़ोन उठाओ",
            "फोन उठाओ",
        )
        for (phrase in phrases) {
            assertEquals(phrase, listOf(CommandStep.AnswerCall), plan(phrase))
        }
    }

    @Test
    fun `hang up phrases claim hang up call`() {
        val phrases = listOf(
            "call kaato",
            "call kaat do",
            "phone kaato",
            "call cut karo",
            "call reject karo",
            "hang up",
            "end the call",
            "कॉल काटो",
            "कॉल काट दो",
        )
        for (phrase in phrases) {
            assertEquals(phrase, listOf(CommandStep.HangUpCall), plan(phrase))
        }
    }

    @Test
    fun `calling a contact still works`() {
        assertEquals(
            listOf(CommandStep.CallContact("rahul")),
            plan("rahul ko call karo"),
        )
        assertEquals(
            listOf(CommandStep.CallContact("rahul")),
            plan("call rahul"),
        )
    }

    @Test
    fun `call control verbs are not contact names`() {
        // "call uthao" must never become CallContact("uthao") — covered by
        // the exact-phrase claim above; a longer sentence stays unclaimed
        // for the agent instead of dialling a verb.
        val parse = NaturalCommandParser.parse("call uthao aur rahul ko batao")
        assertTrue(parse !is CommandParse.Plan || parse.steps.first() == CommandStep.AnswerCall)
    }
}
