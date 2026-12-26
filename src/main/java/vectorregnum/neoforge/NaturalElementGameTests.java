package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;

/** Players keep the element they were born with, unless whoever runs the server gives them another. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class NaturalElementGameTests {
    @GameTest(template = "empty", timeoutTicks = 40, batch = "natural_element")
    public void onlyAnOperatorChangesANature(GameTestHelper test) {
        var player = SpellLinkGameTests.join(test, new BlockPos(1, 2, 1)).player();
        var server = test.getLevel().getServer();
        try {
            var was = ManaData.naturalElement(player);
            var other = was == Element.WATER ? Element.FIRE : Element.WATER;
            String command = "vectorregnum mana nature " + player.getScoreboardName() + " ";
            server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(0), command + other.id());
            test.assertValueEqual(ManaData.naturalElement(player), was, "a player changes nothing");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPermission(2), command + Element.ARCANE.id());
            test.assertValueEqual(ManaData.naturalElement(player), was, "nobody is born arcane");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPermission(2), command + other.id());
            test.assertValueEqual(ManaData.naturalElement(player), other, "an operator does");
        } finally {
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }
}
