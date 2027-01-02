package gov.anzong.androidnga.activity.compose.filter

import org.junit.Assert.*
import org.junit.Test
import sp.phone.common.User

class FilterRulesTest {
    @Test fun websiteResponseIgnoresBlankTokensAndWindowsLineEndings() {
        val (users, words) = FilterWordModel.convertEntity(
            """{"data":{"0":"1\r\n  测试  例子  \r\n 12/甲/乙  13/丁 \r\n"}}""",
        ).getOrThrow()
        assertEquals(listOf("测试", "例子"), words)
        assertEquals(listOf("12/甲/乙", "13/丁"), users)
        assertTrue(FilterWordModel.convertEntity("""{"data":{"0":"1\n\n"}}""").getOrThrow().second.isEmpty())
    }

    @Test fun localInputRejectsInvalidSelfAndDuplicateWhileKeepingOriginalData() {
        val engine = FilterStoreEngine(activeUserIdProvider = { "7" })
        val vm = FilterWordViewModel(engine)
        for ((uid, name) in listOf("" to "A", "01" to "A", "7" to "A", "78" to " ", "abc" to "A")) {
            assertNotNull(vm.saveUser(uid, name))
        }
        assertTrue(engine.userFilterList.isEmpty())
        assertNull(vm.saveUser(" 78 ", " 霜/叶 "))
        assertNotNull(vm.saveUser("78", "其他名字"))
        assertEquals("霜/叶", engine.userFilterList.single().nickName)
        assertTrue(engine.filterUserById("78"))
        assertTrue(engine.filterUserByName("霜/叶"))
        for (text in listOf("", "   ", "[", "(oops")) assertNotNull(vm.saveWord(text, null))
        assertFalse(engine.filterWord("任意标题"))
        assertNull(vm.saveWord("^公告.*", null))
        assertTrue(engine.filterWord("公告更新"))
        assertNotNull(vm.saveWord("^公告.*", null))
    }

    @Test fun editAndSelectionAreAtomicAndKeepUnselectedRules() {
        val users = listOf(User("101", "同名"), User("102", "同名"), User("103", "第三人"))
        val userWrites = mutableListOf<List<String>>()
        val wordWrites = mutableListOf<List<String?>>()
        val engine = FilterStoreEngine(
            initialUsers = users,
            initialWords = listOf(FilterKeyword("旧").apply { isEnabled = true }, FilterKeyword("保留"), FilterKeyword("其他")),
            onUsersChanged = { _, saved -> userWrites.add(saved.map { it.userId }) },
            onWordsChanged = { _, saved -> wordWrites.add(saved.map { it.keyword }) },
        )
        val vm = FilterWordViewModel(engine)
        assertNotNull(vm.saveWord("保留", "旧"))
        assertNotNull(vm.saveWord("新", "已移除"))
        assertTrue(wordWrites.isEmpty())
        assertNull(vm.saveWord("新", "旧"))
        assertEquals(listOf("新", "保留", "其他"), wordWrites.single())
        assertTrue(engine.wordFilterList.first().isEnabled)
        assertFalse(engine.filterWord("旧"))
        assertTrue(engine.filterWord("新"))
        vm.remove(true, setOf("101", "103"))
        vm.remove(false, setOf("新", "其他"))
        assertEquals(listOf("102"), userWrites.single())
        assertTrue(engine.filterUserByName("同名"))
        assertEquals(2, wordWrites.size)
        assertEquals(listOf("保留"), wordWrites.last())
    }
    @Test fun legacyDisplayNameCannotBecomeTheRemovalIdOfAnotherUser() {
        val store = FilterStoreEngine(initialUsers = listOf(User("", "42"), User("42", "另一个人")))
        val vm = FilterWordViewModel(store)
        assertEquals(2, vm.local.users.size)
        vm.remove(true, setOf(vm.local.users.single { it.text == "42" }.id))
        assertEquals("另一个人", store.userFilterList.single().nickName)
    }

    @Test fun websiteKeepsNamesWithoutIdAndMalformedRecordsReadable() {
        val book = RuleBook.website(listOf("17/夏/夜", "18", "雨", "风", "雨"), emptyList())
        assertEquals(listOf("夏/夜", "", "雨", "风"), book.users.map { it.text })
        assertEquals(4, book.users.map { it.id }.distinct().size)
        assertEquals("17", book.users.single { it.matches("夏/夜") }.uid)
    }
}
