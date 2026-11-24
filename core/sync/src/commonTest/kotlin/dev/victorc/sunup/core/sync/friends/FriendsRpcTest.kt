package dev.victorc.sunup.core.sync.friends

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.FriendMorning
import dev.victorc.sunup.core.domain.friends.FriendRequest
import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.friends.Relation
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** What the SQL functions answer, read the way the app reads them. */
class FriendsRpcTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val andrei = Person("u2", "Andrei", "andrei.m", AvatarColor.SKY)

    @Test
    fun aFoundPerson() {
        val rows = json.decodeFromString(
            ListSerializer(PersonRow.serializer()),
            """[{"user_id":"u2","name":"Andrei","username":"andrei.m","avatar_color":"SKY","mutual_friends":2,"relation":"FRIEND"}]""",
        )
        assertThat(rows.single().toDomain()).isEqualTo(FoundPerson(andrei, mutualFriends = 2, relation = Relation.FRIEND))
    }

    @Test
    fun aFriendWhoSharesAndIsUp() {
        val rows = json.decodeFromString(
            ListSerializer(FriendMorningRow.serializer()),
            """[{"user_id":"u2","name":"Andrei","username":"andrei.m","avatar_color":"SKY","shares":true,"up_at":"2026-11-23T06:41:00+00:00","streak":34}]""",
        )
        assertThat(rows.single().toDomain())
            .isEqualTo(FriendMorning(andrei, shares = true, upAt = Instant.parse("2026-11-23T06:41:00Z"), streak = 34))
    }

    @Test
    fun aFriendWhoDoesntShare() {
        val rows = json.decodeFromString(
            ListSerializer(FriendMorningRow.serializer()),
            """[{"user_id":"u2","name":"Andrei","username":"andrei.m","avatar_color":"SKY","shares":false,"up_at":null,"streak":null}]""",
        )
        val friend = rows.single().toDomain()
        assertThat(friend.upAt).isNull()
        assertThat(friend.streak).isNull()
        assertThat(friend.shares).isEqualTo(false)
    }

    @Test
    fun aRequest() {
        val rows = json.decodeFromString(
            ListSerializer(RequestRow.serializer()),
            """[{"user_id":"u2","name":"Andrei","username":"andrei.m","avatar_color":"SKY","incoming":true}]""",
        )
        assertThat(rows.single().toDomain()).isEqualTo(FriendRequest(andrei, incoming = true))
    }

    @Test
    fun anUnknownColourOrRelationFallsBack() {
        val row = PersonRow("u2", "Andrei", "andrei.m", avatarColor = "TEAL", mutualFriends = 0, relation = "SOMETHING_NEW")
        assertThat(row.toDomain().person.color).isEqualTo(AvatarColor.SUN)
        assertThat(row.toDomain().relation).isEqualTo(Relation.NONE)
    }

    @Test
    fun theRequestAnswer() {
        assertThat(relationOf("FRIEND")).isEqualTo(Relation.FRIEND)
        assertThat(relationOf("REQUESTED")).isEqualTo(Relation.REQUESTED)
    }
}
