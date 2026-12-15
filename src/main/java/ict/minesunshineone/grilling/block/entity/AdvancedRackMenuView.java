package ict.minesunshineone.grilling.block.entity;

import ict.minesunshineone.grilling.recipe.AdvancedRackMenuLayout;
import net.kaleidoscope.lib.item.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.Container;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.*;

/** A native menu view delegates its nine mutable cells to the existing CE storage container. */
public final class AdvancedRackMenuView implements InventoryHolder {
    // CE 26.12 wraps the destination in Container. Bind the installed descriptor once,
    // keeping the storage implementation's own extraction policy on either runtime.
    private static final MethodHandle CAN_TAKE = bindCanTake();

    private static MethodHandle bindCanTake() {
        var lookup = MethodHandles.publicLookup();
        var legacy = MethodType.methodType(boolean.class, Object.class, int.class, Item.class);
        try {
            try {
                return lookup.findVirtual(Container.class, "canTakeItem", legacy.changeParameterType(0, Container.class))
                        .asType(legacy.insertParameterTypes(0, Container.class));
            } catch (NoSuchMethodException oldApi) {
                return lookup.findVirtual(Container.class, "canTakeItem", legacy);
            }
        } catch (ReflectiveOperationException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    private final AdvancedRackController rack;
    private final BukkitContainer storage;
    private final Inventory inventory;
    private final Item[] previews=new Item[9];
    private final ItemStack[] previous=new ItemStack[9];
    private final Item deposit;
    private boolean dirty=true;
    public AdvancedRackMenuView(AdvancedRackController rack,BukkitContainer storage){
        this.rack=rack;this.storage=storage;Arrays.fill(previews,Item.empty());
        var button=Items.create("show:kaleidoscope_grilling/advanced_rack/deposit",1);if(button==null||button.isEmpty())throw new IllegalStateException("Rack deposit icon is unavailable");
        button.editMeta(meta->meta.itemName(Component.translatable("gui.kaleidoscope_grilling.rack_deposit").decoration(TextDecoration.ITALIC,false)));deposit=ItemStackUtils.wrap(button);
        inventory=CraftInventoryProxy.INSTANCE.newInstance(CraftEngine.instance().platform().createContainer(new MenuContainer()));
    }
    public AdvancedRackController rack(){return rack;}
    @Override public Inventory getInventory(){return inventory;}
    void changed(){dirty=true;}
    private void refresh(){
        if(!dirty)return;dirty=false;
        for(int cell=0;cell<9;cell++){
            var filter=rack.preview(cell);var before=previous[cell];if(before!=null&&(filter.isEmpty()&&before.isEmpty()||!filter.isEmpty()&&!before.isEmpty()&&filter.isSimilar(before)))continue;
            previous[cell]=filter.clone();if(filter.isEmpty()){previews[cell]=Item.empty();continue;}
            previews[cell]=ItemStackUtils.wrap(filter.asOne());
        }
    }
    private final class MenuContainer implements BukkitContainer {
        @Override public int containerSize(){return AdvancedRackMenuLayout.SIZE;}
        @Override public boolean isEmpty(){return !rack.valid();}
        @Override public Item getItem(int raw){if(!rack.valid())return Item.empty();int cell=AdvancedRackMenuLayout.storage(raw);if(cell>=0)return storage.getItem(cell);if(raw==AdvancedRackMenuLayout.DEPOSIT)return deposit;int filter=AdvancedRackMenuLayout.filter(raw);if(filter<0)return Item.empty();refresh();return previews[filter];}
        @Override public Item removeItem(int raw,int amount){int cell=AdvancedRackMenuLayout.storage(raw);return cell<0?Item.empty():storage.removeItem(cell,amount);}
        @Override public Item removeItemNoUpdate(int raw){int cell=AdvancedRackMenuLayout.storage(raw);return cell<0?Item.empty():storage.removeItemNoUpdate(cell);}
        @Override public void setItem(int raw,Item item){int cell=AdvancedRackMenuLayout.storage(raw);if(cell>=0)storage.setItem(cell,item);}
        @Override public int maxStackSize(){return storage.maxStackSize();}
        @Override public void setMaxStackSize(int count){ }
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player){return storage.stillValid(player);}
        @Override public void setChanged(){storage.setChanged();}
        @Override public void clearContent(){storage.clearContent();}
        @Override public List<Item> contents(){var result=new ArrayList<Item>();for(int raw=0;raw<containerSize();raw++)result.add(getItem(raw));return result;}
        @Override public boolean canPlaceItem(int raw,Item item){int cell=AdvancedRackMenuLayout.storage(raw);return cell>=0&&storage.canPlaceItem(cell,item);}
        // Both descriptors are required: only one overrides the CE default at a time.
        public boolean canTakeItem(Container into, int raw, Item item) {
            return canTakeItem((Object) into, raw, item);
        }
        public boolean canTakeItem(Object into, int raw, Item item) {
            int cell = AdvancedRackMenuLayout.storage(raw);
            if (cell < 0) return false;
            try {
                return (boolean) CAN_TAKE.invokeExact((Container) storage, into, cell, item);
            } catch (RuntimeException | Error error) {
                throw error;
            } catch (Throwable error) {
                throw new IllegalStateException("Cannot check rack extraction", error);
            }
        }
        @Override public WorldPosition position(){return storage.position();}
        @Override public void onOpen(HumanEntity player){storage.onOpen(player);}
        @Override public void onClose(HumanEntity player){storage.onClose(player);}
        @Override public List<HumanEntity> getViewers(){return storage.getViewers();}
        @Override public InventoryHolder getOwner(){return AdvancedRackMenuView.this;}
    }
}
