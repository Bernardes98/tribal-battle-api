package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * The guided tutorial for new players. The client draws the steps; the server only keeps the
 * step, makes sure it moves forward, and pays the small reward once at the end.
 *
 * <ol start="0">
 *   <li>welcome</li><li>resources</li><li>farm</li><li>open the lumber camp</li>
 *   <li>upgrade the lumber camp</li><li>queue</li><li>open the world map</li>
 *   <li>back to the village</li><li>quests</li><li>done: claim the reward</li>
 * </ol>
 */
public final class Tutorial {

    /** Step where the player upgrades the lumber camp; the server checks it really happened. */
    public static final int UPGRADE_STEP = 4;
    /** Last step: the reward is waiting. */
    public static final int LAST_STEP = 9;
    /** The tutorial is over (finished or skipped). */
    public static final int FINISHED = 10;
    /** Paid once, into the village the player is looking at. */
    public static final Resources REWARD = new Resources(250, 250, 250);

    private Tutorial() {
    }
}
