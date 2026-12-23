package com.justwent.androidnga.bu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import sp.phone.common.User

class UserSnapshotCodecTest {

    @Test
    fun roundTripPreservesEmptyAndPopulatedAccountsWithSpecialCharacters() {
        val cases = listOf(
            emptyList(),
            listOf(
                User("10001", "普通用户", "cid_abc").apply { avatarUrl = "https://img.nga.178.com/a.png" },
                User("10002", "含;分号:冒号\n换行😀", null).apply { avatarUrl = "" },
                User("10003", null, "cid;with:delimiters"),
            ),
        )

        cases.forEach { expected ->
            val decoded = UserSnapshotCodec.decode(UserSnapshotCodec.encode(expected))
            assertEquals(expected.size, decoded?.size)
            expected.zip(decoded.orEmpty()).forEach { (want, got) ->
                assertEquals(want.userId, got.userId)
                assertEquals(want.nickName, got.nickName)
                assertEquals(want.cid, got.cid)
                assertEquals(want.avatarUrl, got.avatarUrl)
            }
        }
    }

    @Test
    fun malformedPayloadsReturnNullSoCallersFallBackToDatabase() {
        listOf(
            "",
            "v2:0;",
            "v1:",
            "v1:-1;",
            "v1:1;2:ab;extra",
            "v1:1;5:10001;4:nick;3:cid;-1;trailing",
            "v1:1;10:short;",
            "v1:1;-1;-1;-1;-1;",
        ).forEach { corrupt ->
            assertNull("Expected null for corrupt payload: $corrupt", UserSnapshotCodec.decode(corrupt))
        }
    }
}
