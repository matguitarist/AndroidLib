package io.github.matguitarist.androidlib.qr

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class QrConsumerRulesTest {
    @Test
    fun consumerRulesKeepComponentRegistrarConstructorsForR8FullMode() {
        val rules = File("consumer-rules.pro").readText()
        val hasRule = Regex(
            """-keep\s+class\s+\*\s+implements\s+com\.google\.firebase\.components\.ComponentRegistrar\s*\{[^}]*<init>\s*\(\s*\)\s*;[^}]*\}""",
            RegexOption.DOT_MATCHES_ALL,
        ).containsMatchIn(rules)
        assertTrue(
            "consumer-rules.pro must keep no-arg <init>() on ComponentRegistrar implementations for ML Kit under R8 full mode",
            hasRule,
        )
    }
}
