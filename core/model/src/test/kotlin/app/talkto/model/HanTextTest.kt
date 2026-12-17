package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HanTextTest {
    @Test fun `spaces between Chinese characters go, all other spaces stay`() {
        assertEquals("这并不是告别。新的", HanText.join("这 并 不 是 告 别 。 新 的"))
        assertEquals("我用 Android 手机 2 部", HanText.join("我 用 Android 手 机 2 部"))
        assertEquals("hello world", HanText.join("hello world"))
        assertEquals("다리 밑 수직", HanText.join("다리 밑 수직"))
    }
}
