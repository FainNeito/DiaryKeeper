package com.p2wn.diary.listeners;

import com.p2wn.diary.DiaryPlugin;
import com.p2wn.diary.util.DiaryTextValidator;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.Form;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Optional Floodgate interaction for clients without a usable book button. */
public final class MobileDiary implements Listener {
    private final DiaryPlugin plugin;
    private final FloodgateApi api;

    public MobileDiary(DiaryPlugin plugin) {
        this(plugin, FloodgateApi.getInstance());
    }

    MobileDiary(DiaryPlugin plugin, FloodgateApi api) {
        this.plugin = plugin;
        this.api = Objects.requireNonNull(api);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        Player player = event.getPlayer();
        var inventory = player.getInventory();
        ItemStack held = inventory.getItemInMainHand();
        if (!plugin.diaryItem().isDiary(held) || !api.isFloodgatePlayer(player.getUniqueId())) return;
        new Session(player.getUniqueId(), inventory.getHeldItemSlot(), held.clone()).view(player, 0);
    }

    static boolean validEdit(int page, int count, String text) {
        return page >= 0 && page <= count && page < 100 && count <= 100
                && text != null && text.length() <= 256 && !text.isBlank()
                && !text.contains("\u00a7") && DiaryTextValidator.isAllowedBookText(text, false);
    }

    static boolean canSave(DiaryPlugin plugin, Player player, int slot, ItemStack snapshot) {
        var inventory = player.getInventory();
        ItemStack held = inventory.getItemInMainHand();
        return player.isOnline() && inventory.getHeldItemSlot() == slot && held.equals(snapshot)
                && plugin.diaryItem().isDiary(held)
                && player.getUniqueId().equals(plugin.diaryItem().getOwner(held));
    }

    private final class Session {
        final UUID id;
        final int slot;
        final ItemStack snapshot;
        final BookMeta book;

        Session(UUID id, int slot, ItemStack snapshot) {
            this.id = id;
            this.slot = slot;
            this.snapshot = snapshot;
            this.book = (BookMeta) snapshot.getItemMeta();
        }

        void send(Player player, Form form) {
            if (!api.sendForm(id, form)) player.sendMessage("Could not open your diary. Try again.");
        }

        // Floodgate callbacks may run off-thread. Revalidate before every transition.
        void resume(Consumer<Player> action) {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player player = Bukkit.getPlayer(id);
                if (player == null || !api.isFloodgatePlayer(id)) return;
                var inventory = player.getInventory();
                if (slot != inventory.getHeldItemSlot() || !snapshot.equals(inventory.getItemInMainHand())) {
                    player.sendMessage("Your held diary changed. Reopen it to continue.");
                    return;
                }
                action.accept(player);
            });
        }

        void view(Player player, int page) {
            int count = book.getPageCount();
            String text = count == 0 ? "" : book.getPage(page + 1);
            var form = SimpleForm.builder().title("Diary · " + (page + 1) + " / " + Math.max(1, count))
                    .content(count == 0 ? "This diary is empty." : text);
            var actions = new ArrayList<Consumer<Player>>();
            if (page > 0) {
                form.button("Previous");
                actions.add(p -> view(p, page - 1));
            }
            if (page + 1 < count) {
                form.button("Next");
                actions.add(p -> view(p, page + 1));
            }
            if (canSave(plugin, player, slot, snapshot)) {
                if (count > 0 && text.length() <= 256 && !text.contains("\n") && !text.contains("\r")) {
                    form.button("Edit page");
                    actions.add(p -> edit(p, page, text));
                }
                if (page + 1 >= count && count < 100) {
                    form.button("Add page");
                    actions.add(p -> edit(p, count, ""));
                }
            }
            send(player, form.button("Close").validResultHandler(response -> {
                int button = response.clickedButtonId();
                if (button >= 0 && button < actions.size()) resume(actions.get(button));
            }).build());
        }

        void edit(Player player, int page, String original) {
            send(player, CustomForm.builder().title("Diary · Page " + (page + 1))
                    .input("Up to 256 characters", "Write here", original)
                    .validResultHandler(response -> {
                        String text = response.asInput(0);
                        resume(p -> {
                            if (!validEdit(page, book.getPageCount(), text)) {
                                p.sendMessage("Use 1 to 256 plain text characters. Nothing saved.");
                                return;
                            }
                            if (original.equals(text)) return;
                            send(p, SimpleForm.builder().title("Save page " + (page + 1) + "?")
                                    .content(text).button("Save").button("Cancel")
                                    .validResultHandler(choice -> {
                                        if (choice.clickedButtonId() == 0) resume(who -> save(who, page, text));
                                    }).build());
                        });
                    }).build());
        }

        void save(Player player, int page, String text) {
            if (!canSave(plugin, player, slot, snapshot)) return;
            BookMeta next = book.clone();
            if (page == book.getPageCount()) next.addPage(text);
            else next.setPage(page + 1, text);
            var event = new PlayerEditBookEvent(player, slot, book, next, false);
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled() || event.isSigning() || !canSave(plugin, player, slot, snapshot)) return;
            ItemStack updated = snapshot.clone();
            if (!updated.setItemMeta(event.getNewBookMeta()) || !plugin.diaryItem().isDiary(updated)
                    || !id.equals(plugin.diaryItem().getOwner(updated))) return;
            player.getInventory().setItem(slot, updated);
            player.sendMessage("Diary page saved.");
        }
    }
}
