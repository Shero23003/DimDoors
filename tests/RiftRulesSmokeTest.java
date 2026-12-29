import org.dimdev.dimdoors.block.entity.RiftRules;

public class RiftRulesSmokeTest {
    public static void main(String[] args) {
        assert RiftRules.canContain(59.9f, 60, false);
        assert !RiftRules.canContain(60, 60, false);
        assert RiftRules.canContain(119.9f, 120, false);
        assert !RiftRules.canContain(120, 120, false);
        assert RiftRules.canContain(600, 120, true);
        assert RiftRules.grow(0, 1, 600) == 1;
        assert RiftRules.grow(600, 1, 600) == 600;
        assert RiftRules.absorb(400, 300, 600) == 600;
        assert RiftRules.absorb(60, 1, 600) == 61;
        assert RiftRules.spawnChance(2, .003) > RiftRules.spawnChance(1, .003);
        assert RiftRules.spawnChance(1000, .003) == .5;
        assert RiftRules.spawnChance(4, 0) == 0;
        System.out.println("RiftRules smoke tests passed");
    }
}
