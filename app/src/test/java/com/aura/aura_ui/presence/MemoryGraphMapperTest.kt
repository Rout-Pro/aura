package com.aura.aura_ui.presence

import com.aura.aura_ui.agent.memory.Commitment
import com.aura.aura_ui.agent.memory.MemoryEntry
import com.aura.aura_ui.agent.memory.MemoryType
import com.aura.aura_ui.collective.RelationOrigin
import com.aura.aura_ui.ecosystem.EcoDocument
import com.aura.aura_ui.ecosystem.EcoGraphLink
import com.aura.aura_ui.presence.graph.GraphNodeKind
import com.aura.aura_ui.presence.graph.MemoryGraphLayout
import com.aura.aura_ui.presence.graph.MemoryGraphMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryGraphMapperTest {

    private fun memory(
        id: String,
        text: String,
        pinned: Boolean = false,
        subject: String = "",
        type: MemoryType = MemoryType.USER,
    ) = MemoryEntry(
        id = id,
        type = type,
        text = text,
        sensitive = false,
        createdAtEpochMs = 1_700_000_000_000L,
        pinned = pinned,
        subject = subject,
    )

    @Test fun `empty store maps to an empty graph, never decoration`() {
        val graph = MemoryGraphMapper.build(emptyList())
        assertTrue(graph.isEmpty)
        assertTrue(graph.edges.isEmpty())
        assertTrue(MemoryGraphLayout.place(graph).isEmpty())
    }

    @Test fun `pinned memories are user-confirmed, unpinned are Iris-saved`() {
        val graph = MemoryGraphMapper.build(
            listOf(
                memory("a", "Vegetarian khana pasand hai", pinned = true),
                memory("b", "Subah jaldi uthna hai gym ke liye"),
            ),
        )
        val a = graph.node(MemoryGraphMapper.memoryNodeId("a"))!!
        val b = graph.node(MemoryGraphMapper.memoryNodeId("b"))!!
        assertEquals(RelationOrigin.USER_CONFIRMED, a.origin)
        assertEquals(RelationOrigin.AI_INFERRED, b.origin)
        assertEquals(GraphNodeKind.FACT, a.kind)
    }

    @Test fun `shared words make an inferred edge labelled as keyword link`() {
        val graph = MemoryGraphMapper.build(
            listOf(
                memory("a", "Cricket match dekhna pasand hai stadium mein"),
                memory("b", "Cricket stadium tickets book karne hain"),
                memory("c", "Piano seekhna hai dheere dheere"),
            ),
        )
        val edge = graph.edges.single {
            setOf(it.fromId, it.toId) == setOf(
                MemoryGraphMapper.memoryNodeId("a"),
                MemoryGraphMapper.memoryNodeId("b"),
            )
        }
        assertEquals(RelationOrigin.AI_INFERRED, edge.origin)
        assertTrue(edge.label.startsWith("Shared words:"))
        assertTrue(edge.label.contains("cricket"))
        // The unrelated memory stays unconnected — no invented links.
        assertTrue(graph.edgesOf(MemoryGraphMapper.memoryNodeId("c")).isEmpty())
    }

    @Test fun `same subject links inferred, user workspace links confirmed`() {
        val doc = EcoDocument(
            id = "doc1", name = "Diet plan.pdf", mimeType = "application/pdf",
            sizeBytes = 10, importedAtEpochMs = 1L,
        )
        val graph = MemoryGraphMapper.build(
            memories = listOf(
                memory("a", "Vegetarian hai", subject = "diet"),
                memory("b", "Chicken khana shuru kiya", subject = "diet"),
            ),
            documents = listOf(doc),
            links = listOf(
                EcoGraphLink(
                    id = "l1", fromKind = "document", fromId = "doc1",
                    fromLabel = "Diet plan.pdf", toKind = "memory", toId = "a",
                    toLabel = "Vegetarian hai", relation = "supports",
                    createdAtEpochMs = 2L,
                ),
                // Endpoint not in the graph: dropped, never faked into a node.
                EcoGraphLink(
                    id = "l2", fromKind = "project", fromId = "p9",
                    fromLabel = "Ghost", toKind = "memory", toId = "a",
                    toLabel = "Vegetarian hai", relation = "related",
                    createdAtEpochMs = 3L,
                ),
            ),
        )
        val subjectEdge = graph.edges.single { it.label.startsWith("Same subject") }
        assertEquals(RelationOrigin.AI_INFERRED, subjectEdge.origin)
        val userEdge = graph.edges.single { it.origin == RelationOrigin.USER_CONFIRMED }
        assertTrue(userEdge.label.startsWith("Linked by you"))
        assertEquals(3, graph.nodes.size)
        val docNode = graph.node(MemoryGraphMapper.documentNodeId("doc1"))!!
        assertEquals(GraphNodeKind.DOCUMENT, docNode.kind)
        assertEquals(RelationOrigin.USER_CONFIRMED, docNode.origin)
    }

    @Test fun `open reminders are nodes, done ones are not`() {
        val graph = MemoryGraphMapper.build(
            memories = emptyList(),
            commitments = listOf(
                Commitment("r1", "Dawai leni hai", dueAtEpochMs = 5L, done = false),
                Commitment("r2", "Purana kaam", dueAtEpochMs = 6L, done = true),
            ),
        )
        assertEquals(1, graph.nodes.size)
        assertEquals(GraphNodeKind.REMINDER, graph.nodes[0].kind)
        assertEquals(RelationOrigin.USER_CONFIRMED, graph.nodes[0].origin)
    }

    @Test fun `search filters nodes and keeps only inner edges`() {
        val graph = MemoryGraphMapper.build(
            listOf(
                memory("a", "Cricket match stadium"),
                memory("b", "Cricket stadium tickets"),
                memory("c", "Piano practice roz"),
            ),
        )
        val found = MemoryGraphMapper.search(graph, "cricket")
        assertEquals(2, found.nodes.size)
        assertEquals(1, found.edges.size)
        assertTrue(MemoryGraphMapper.search(graph, "zzzz").isEmpty)
        assertEquals(graph.nodes.size, MemoryGraphMapper.search(graph, "").nodes.size)
    }

    @Test fun `layout is deterministic, bounded and hit-tests`() {
        val graph = MemoryGraphMapper.build(
            (1..24).map { memory("m$it", "Memory number $it about topic$it", pinned = it == 1) },
        )
        val first = MemoryGraphLayout.place(graph)
        val second = MemoryGraphLayout.place(graph)
        assertEquals(first, second)
        first.forEach { p ->
            assertTrue(p.x in 0f..1f && p.y in 0f..1f)
        }
        // Pinned node sits at the centre.
        assertEquals(MemoryGraphMapper.memoryNodeId("m1"), first[0].node.id)
        assertEquals(0.5f, first[0].x)
        val hit = MemoryGraphLayout.hitTest(first, first[3].x, first[3].y, 0.05f)
        assertEquals(first[3].node.id, hit?.node?.id)
        assertEquals(null, MemoryGraphLayout.hitTest(first, -1f, -1f, 0.01f))
    }
}
