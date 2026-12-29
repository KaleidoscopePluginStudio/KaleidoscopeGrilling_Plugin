package ict.minesunshineone.grilling.recipe;

import net.momirealms.craftengine.core.util.Direction;
import java.util.List;

public final class ApplianceShapes {
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) {
        // Rotate the north-facing model around the centre of the block, like the display slots.
        public Box rotate(Direction facing) {
            return switch (facing) {
                case EAST -> new Box(16 - maxZ, y, x, 16 - z, maxY, maxX);
                case SOUTH -> new Box(16 - maxX, y, 16 - maxZ, 16 - x, maxY, 16 - z);
                case WEST -> new Box(z, y, 16 - maxX, maxZ, maxY, 16 - x);
                default -> this;
            };
        }
    }
    public static final Box PLATE=new Box(1,0,1,15,7,15);
    public static final List<Box> BOTTLES=List.of(new Box(5,0,5,11,12.25,11),new Box(2,0,4,15,12.25,14),new Box(2,0,1.25,15,12.25,15),new Box(.75,0,1.75,15,12.25,16));
    private static final Box GRILL_Z=new Box(0,0,2,16,4,14),GRILL_X=new Box(2,0,0,14,4,16);
    private ApplianceShapes(){ }
    public static Box grill(Direction facing){return facing.axis()==Direction.Axis.X?GRILL_X:GRILL_Z;}
}
