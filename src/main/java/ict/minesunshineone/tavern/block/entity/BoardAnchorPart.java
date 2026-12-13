package ict.minesunshineone.tavern.block.entity;

import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import java.util.UUID;

/** Each physical half records the furniture identity; unloading never destroys its partner. */
public final class BoardAnchorPart extends BlockEntityController {
    private UUID owner;
    private volatile boolean upper;
    public BoardAnchorPart(BlockEntity entity){super(entity);}
    public UUID owner(){return owner;}
    public boolean upper(){return upper;}
    public void attach(UUID value){attach(value,false);}
    public void attach(UUID value,boolean upper){owner=value;this.upper=upper;blockEntity.world.blockEntityChanged(blockEntity.pos);}
    @Override public void saveCustomData(CompoundTag data){if(owner!=null)data.putString("board_owner",owner.toString());data.putBoolean("board_upper",upper);}
    @Override public void loadCustomData(CompoundTag data){String value=data.getString("board_owner","");owner=value.isEmpty()?null:UUID.fromString(value);upper=data.getBoolean("board_upper",false);}
    @Override public void onLoad(){if(owner!=null)BoardAnchors.partLoaded(owner);}
    @Override public void onRemove(){if(owner!=null)BoardAnchors.removed(owner,upper);}
}
