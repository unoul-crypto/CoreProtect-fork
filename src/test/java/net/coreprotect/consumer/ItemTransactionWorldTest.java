package net.coreprotect.consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import net.coreprotect.config.ConfigHandler;
import net.coreprotect.database.logger.ItemLogger;

class ItemTransactionWorldTest {

    @Test
    void separatesCraftingAndExternalInventoryAtTheSameCoordinates() {
        World firstWorld = mock(World.class);
        World secondWorld = mock(World.class);
        when(firstWorld.getUID()).thenReturn(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        when(secondWorld.getUID()).thenReturn(UUID.fromString("00000000-0000-0000-0000-000000000002"));
        Location first = new Location(firstWorld, 12, 64, -6);
        Location second = new Location(secondWorld, 12, 64, -6);
        String firstKey = ItemLogger.getLoggingId("ItemTester", first);
        String secondKey = ItemLogger.getLoggingId("ItemTester", second);
        assertNotEquals(firstKey, secondKey);
        ItemStack crafted = mock(ItemStack.class);
        ItemStack restored = mock(ItemStack.class);

        try {
            assertEquals(0, Queue.addPendingItems(ConfigHandler.itemsCrafted, "ItemTester", first, crafted));
            assertEquals(0, Queue.addPendingItems(ConfigHandler.itemsCrafted, "ItemTester", second, crafted));
            assertEquals(1, Queue.addPendingItems(ConfigHandler.itemsExternalAdd, "ItemTester", first, restored));
            assertEquals(1, Queue.addPendingItems(ConfigHandler.itemsExternalAdd, "ItemTester", second, restored));

            ItemLogger.prepare(first, 0, "itemtester");

            assertFalse(ConfigHandler.itemsCrafted.containsKey(firstKey));
            assertFalse(ConfigHandler.itemsExternalAdd.containsKey(firstKey));
            assertEquals(List.of(crafted), ConfigHandler.itemsCrafted.get(secondKey));
            assertEquals(List.of(restored), ConfigHandler.itemsExternalAdd.get(secondKey));
        }
        finally {
            for (String key : List.of(firstKey, secondKey)) {
                ConfigHandler.itemsCrafted.remove(key);
                ConfigHandler.itemsExternalAdd.remove(key);
                ConfigHandler.loggingItem.remove(key);
            }
        }
    }
}
