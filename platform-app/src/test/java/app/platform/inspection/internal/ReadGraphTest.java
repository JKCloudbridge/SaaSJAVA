package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which templates may read which: no loop of any length, and a bounded chain (X1, ADR-0322), with no database. */
class ReadGraphTest {

    private static final UUID A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-4000-8000-00000000000c");
    private static final UUID D = UUID.fromString("00000000-0000-4000-8000-00000000000d");

    @Test
    void aTemplateThatReadsNothingIsAlwaysAllowed() {
        assertThat(new ReadGraph().judge(A, Set.of(), 5)).isNull();
    }

    @Test
    void aTemplateThatReadsItselfIsALoop() {
        assertThat(new ReadGraph().judge(A, Set.of(A), 5)).isEqualTo(ReadGraph.Refusal.CYCLE);
    }

    @Test
    void aReadsBReadsAIsALoop() {
        ReadGraph graph = new ReadGraph();
        graph.add(B, A);

        assertThat(graph.judge(A, Set.of(B), 5)).isEqualTo(ReadGraph.Refusal.CYCLE);
    }

    @Test
    void aReadsBReadsCReadsAIsALoopOfThree() {
        ReadGraph graph = new ReadGraph();
        graph.add(B, C);
        graph.add(C, A);

        assertThat(graph.judge(A, Set.of(B), 5)).isEqualTo(ReadGraph.Refusal.CYCLE);
    }

    @Test
    void twoTemplatesThatReadTheSameThirdAreNotALoop() {
        ReadGraph graph = new ReadGraph();
        graph.add(B, C);

        assertThat(graph.judge(A, Set.of(C), 5)).isNull();
        assertThat(graph.judge(A, Set.of(B, C), 5)).isNull();
    }

    @Test
    void aChainAsLongAsTheBoundIsAllowedAndOneMoreIsNot() {
        ReadGraph graph = new ReadGraph();
        graph.add(B, C);
        graph.add(C, D);

        assertThat(graph.judge(A, Set.of(B), 3)).isNull();
        assertThat(graph.judge(A, Set.of(B), 2)).isEqualTo(ReadGraph.Refusal.CHAIN);
    }

    @Test
    void theChainCountsWhatReadsTheTemplateAsWellAsWhatItReads() {
        ReadGraph graph = new ReadGraph();
        graph.add(D, A);
        graph.add(C, D);
        graph.add(B, C);

        // B reads C reads D reads A, and now A would read a fifth template: four above plus one below.
        assertThat(graph.judge(A, Set.of(UUID.randomUUID()), 4)).isNull();
        assertThat(graph.judge(A, Set.of(UUID.randomUUID()), 3)).isEqualTo(ReadGraph.Refusal.CHAIN);
    }

    @Test
    void aNewRevisionReplacesWhatTheOldOneRead() {
        ReadGraph graph = new ReadGraph();
        graph.add(B, A);
        graph.forget(B);

        assertThat(graph.judge(A, Set.of(B), 5)).isNull();
    }
}
