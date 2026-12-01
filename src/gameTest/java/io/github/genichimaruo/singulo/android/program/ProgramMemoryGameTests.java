package io.github.genichimaruo.singulo.android.program;

import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ProgramMemoryGameTests {
    private ProgramMemoryGameTests() {}

    @GameTest(template = "empty")
    public static void programsShareTheirServerMemoryAllowance(GameTestHelper h) {
        Program p = Program.compile("caption = 'abcdefgh'\nwait(1)\n");
        Vm.Host pause = (name, args) -> Vm.PENDING;
        int image = p.imageUnits();
        ProgramMemoryPool server = new ProgramMemoryPool(2 * image + 19);
        Vm first = p.start(1, server);
        h.assertTrue(server.reserved() == image, "Starting an idle VM did not reserve its code");
        h.assertTrue(first.run(pause, 1) == Vm.State.RUNNING && server.reserved() >= image + 10,
                "The first slice retained a value without reserving space");

        Vm second = p.start(1, server);
        int before = server.reserved();
        try {
            p.start(1, server);
            h.fail("Started a third compiled image without space");
        } catch (ProgramError e) {
            h.assertTrue(e.key().equals("too_big") && before == server.reserved(), "A failed start changed the reservation");
        }
        h.assertTrue(second.run(pause, 100) == Vm.State.ERROR && "too_big".equals(second.error().key()),
                "Two VMs retained more than the shared allowance");
        h.assertTrue(first.run(pause, 100) == Vm.State.WAITING && server.reserved() > 0,
                "A failed neighbor reclaimed live or suspended data");
        first.close();
        first.close();
        second.close();
        h.assertTrue(server.reserved() == 0, "Closing the VMs did not return exactly their reservations");

        Vm restarted = p.start(3, server);
        h.assertTrue(restarted.run(pause, 100) == Vm.State.WAITING, "Released space was unavailable after restart");
        restarted.resume(null);
        h.assertTrue(restarted.run(pause, 100) == Vm.State.DONE && server.reserved() == 0,
                "Successful completion left a reservation");
        Vm removed = p.start(4, server);
        h.assertTrue(removed.run((name, args) -> {
            removed.close();
            return Vm.PENDING;
        }, 100) == Vm.State.DONE && server.reserved() == 0, "Removal inside a host action resurrected the VM");
        h.assertTrue(restarted.line() == 2, "Releasing code erased the final source line");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void programChargesRetainedValuesAcrossWaitAndReturn(GameTestHelper h) {
        // Tiny test quota and ordinary values exercise the same reachability check as the production limit.
        var code = Compiler.compile("def collect(item):\n    return wait(1)\nbase = 'abcdefgh'\nother = collect(base)\n");
        Vm.Host pause = (name, args) -> Vm.PENDING;
        Vm shared = new Vm(code, 1, 16);
        h.assertTrue(shared.run(pause, 100) == Vm.State.WAITING, "The argument alias was charged twice");
        shared.resume(null);
        h.assertTrue(shared.run(pause, 100) == Vm.State.DONE, "A small program should fit after returning");

        Vm separate = new Vm(code, 1, 16);
        h.assertTrue(separate.run(pause, 100) == Vm.State.WAITING, "The local frame should fit");
        separate.resume("ijklmnop");
        h.assertTrue(separate.state() == Vm.State.ERROR && separate.error().key().equals("too_big"),
                "Resuming must count the existing locals and globals along with the result");
        h.assertTrue(separate.global("base") == null, "A stopped VM retained its old values");

        Values.PList sample = new Values.PList(List.of());
        sample.add(sample);
        h.assertTrue(Values.repr(sample).equals("[[...]]") && Values.eq(sample, sample), "Recursive list formatting or identity");
        // Similar long display labels cost more to compare than short numbers in an ordinary list.
        var work = new Values.Work();
        String label = "Machinery ".repeat(26);
        var left = new Values.PList(java.util.Collections.nCopies(4, label));
        var right = new Values.PList(java.util.Collections.nCopies(4, new String(label.toCharArray())));
        h.assertTrue(Boolean.TRUE.equals(Values.binary(Values.EQ, left, right, work)) && work.extraSteps() > 0,
                "List equality ignored text comparison work");
        work.reset();
        h.assertTrue(Boolean.TRUE.equals(Values.binary(Values.EQ, 7L, 7L, work)) && work.extraSteps() == 0,
                "An ordinary numeric comparison was overcharged");
        h.succeed();
    }
}
