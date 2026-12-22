package ict.minesunshineone.grilling.recipe;
import net.kaleidoscope.lib.recipe.PlayerStoragePlan;

import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Deductions and output share one draft; supports MC 1.21.1-26.3 inventories (41+ slots) without touching armor or extra equipment slots. */
public record SkewerBookPlan(List<ItemStack> inventory,ItemStack excess) {
    private static final int MIN_PLAYER_INVENTORY_SIZE = 41;
    private static final int STORAGE_SLOTS = 36;
    private static final int OFFHAND_SLOT = 40;

    public static SkewerBookPlan craft(List<ItemStack> before,int selected,int stickSlot,SkewerBookRules.Reservation reservation,boolean creative,ItemStack output){
        if(before.size()<MIN_PLAYER_INVENTORY_SIZE||selected<0||selected>8||stickSlot!=selected&&stickSlot!=OFFHAND_SLOT||!reservation.complete()||reservation.amounts().isEmpty()||before.get(stickSlot).isEmpty()||output==null||output.isEmpty()||output.getAmount()!=1)throw new IllegalArgumentException("Invalid skewer book inventory plan");
        var next=new ArrayList<>(before.stream().map(ItemStack::clone).toList());
        for(var entry:reservation.amounts().entrySet()){
            int slot=entry.getKey(),count=entry.getValue();if(slot<0||slot>=STORAGE_SLOTS||slot==selected||count<1||before.get(slot).getAmount()<count)throw new IllegalArgumentException("Invalid reserved ingredient");
            if(!creative)next.set(slot,before.get(slot).asQuantity(before.get(slot).getAmount()-count));
        }
        if(!creative)next.set(stickSlot,before.get(stickSlot).asQuantity(before.get(stickSlot).getAmount()-1));
        return deliver(next,selected,output);
    }
    public static SkewerBookPlan take(List<ItemStack> before,int selected,ItemStack book){
        if(before.size()<MIN_PLAYER_INVENTORY_SIZE||selected<0||selected>8||book==null||book.isEmpty()||book.getAmount()!=1)throw new IllegalArgumentException("Invalid returned skewer book");
        return deliver(new ArrayList<>(before.stream().map(ItemStack::clone).toList()),selected,book);
    }
    private static SkewerBookPlan deliver(ArrayList<ItemStack> next,int selected,ItemStack output){
        var storage=new ArrayList<>(next.subList(0,STORAGE_SLOTS));storage.add(next.get(OFFHAND_SLOT));var delivery=PlayerStoragePlan.add(storage,selected,output);
        for(int slot=0;slot<STORAGE_SLOTS;slot++)next.set(slot,delivery.inventory().get(slot));next.set(OFFHAND_SLOT,delivery.inventory().get(STORAGE_SLOTS));
        return new SkewerBookPlan(List.copyOf(next),delivery.excess());
    }
}
