package com.p2wn.diary.listeners;

import com.p2wn.diary.DiaryPlugin;
import com.p2wn.diary.item.DiaryItem;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BookMeta;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.plugin.PluginManager;
import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.cumulus.form.Form;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.form.impl.FormImpl;
import org.geysermc.cumulus.response.SimpleFormResponse;
import org.geysermc.cumulus.response.CustomFormResponse;
import org.geysermc.cumulus.response.result.FormResponseResult;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class MobileDiaryTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    @SuppressWarnings({"unchecked", "rawtypes"})
    void bedrockOnlyOwnerPreviewHonorsEventCancellation(boolean cancel) throws Exception {
        var plugin = mock(DiaryPlugin.class);
        var api = mock(FloodgateApi.class);
        var listener = new MobileDiary(plugin, api);
        var items = mock(DiaryItem.class);
        var player = mock(Player.class);
        var inventory = mock(PlayerInventory.class);
        var held = mock(ItemStack.class);
        var meta = mock(BookMeta.class);
        var next = mock(BookMeta.class);
        var id = UUID.randomUUID();
        var event = new PlayerToggleSneakEvent(player, true);
        when(plugin.diaryItem()).thenReturn(items);
        when(plugin.isEnabled()).thenReturn(true);
        when(player.isOnline()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(id);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItemInMainHand()).thenReturn(held);
        when(held.clone()).thenReturn(held);
        when(held.getItemMeta()).thenReturn(meta);
        when(meta.clone()).thenReturn(next);
        when(next.clone()).thenReturn(next);
        when(held.setItemMeta(next)).thenReturn(true);
        listener.onSneak(event);
        verifyNoInteractions(api);
        when(items.isDiary(held)).thenReturn(true);
        listener.onSneak(event);
        verify(api, never()).sendForm(eq(id), any(Form.class));
        when(api.isFloodgatePlayer(id)).thenReturn(true);
        var forms = new java.util.ArrayDeque<Form>();
        when(api.sendForm(eq(id), any(Form.class))).thenAnswer(a -> forms.add(a.getArgument(1)));
        listener.onSneak(event);
        assertEquals(1, ((SimpleForm) forms.remove()).buttons().size()); // close only
        when(items.getOwner(held)).thenReturn(id);
        var scheduler = mock(BukkitScheduler.class);
        var manager = mock(PluginManager.class);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(a -> {
            a.getArgument(1, Runnable.class).run();
            return null;
        });
        doAnswer(a -> {
            a.getArgument(0, PlayerEditBookEvent.class).setCancelled(cancel);
            return null;
        }).when(manager).callEvent(any(PlayerEditBookEvent.class));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
            listener.onSneak(event);
            var button = mock(SimpleFormResponse.class);
            var input = mock(CustomFormResponse.class);
            when(input.asInput(0)).thenReturn("Dear diary");
            ((FormImpl) forms.remove()).callResultHandler(FormResponseResult.valid(button));
            ((FormImpl) forms.remove()).callResultHandler(FormResponseResult.valid(input));
            verify(inventory, never()).setItem(anyInt(), any(ItemStack.class));
            assertEquals("Dear diary", ((SimpleForm) forms.peek()).content());
            ((FormImpl) forms.remove()).callResultHandler(FormResponseResult.valid(button));
            verify(manager).callEvent(any(PlayerEditBookEvent.class));
            verify(next).addPage("Dear diary");
            verify(inventory, times(cancel ? 0 : 1)).setItem(0, held);
        }
    }

    @Test void rejectOversizedInvalidAndUnreachablePages() {
        assertTrue(MobileDiary.validEdit(0, 0, "It's a diary, yes."));
        assertTrue(MobileDiary.validEdit(99, 99, "End"));
        assertFalse(MobileDiary.validEdit(100, 100, "Overflow"));
        assertFalse(MobileDiary.validEdit(2, 1, "Gap"));
        assertFalse(MobileDiary.validEdit(-1, 1, "Bad index"));
        assertFalse(MobileDiary.validEdit(0, 1, "x".repeat(257)));
        assertFalse(MobileDiary.validEdit(0, 1, "bad" + (char)0));
    }

    @Test void staleSlotReplacedDiaryAndLostOwnershipCannotSave() {
        var plugin = mock(DiaryPlugin.class);
        var items = mock(DiaryItem.class);
        var player = mock(Player.class);
        var inventory = mock(PlayerInventory.class);
        var held = mock(ItemStack.class);
        var meta = mock(BookMeta.class);
        var id = UUID.randomUUID();
        when(plugin.diaryItem()).thenReturn(items);
        when(player.isOnline()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(id);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getHeldItemSlot()).thenReturn(3);
        when(inventory.getItemInMainHand()).thenReturn(held);
        when(items.isDiary(held)).thenReturn(true);
        when(items.getOwner(held)).thenReturn(id);
        when(held.getItemMeta()).thenReturn(meta);
        assertTrue(MobileDiary.canSave(plugin, player, 3, held));
        assertFalse(MobileDiary.canSave(plugin, player, 2, held));
        assertFalse(MobileDiary.canSave(plugin, player, 3, mock(ItemStack.class)));
        when(items.getOwner(held)).thenReturn(UUID.randomUUID());
        assertFalse(MobileDiary.canSave(plugin, player, 3, held));
    }
}
