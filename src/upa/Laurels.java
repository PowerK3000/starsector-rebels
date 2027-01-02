package upa;

import com.fs.starfarer.api.Global;
import exerelin.campaign.intel.MilestoneTracker;

/** Our entries in Nexerelin's list of milestones. Its own setting decides whether they count. */
final class Laurels {
    private Laurels(){}
    static void award(String id){
        try{MilestoneTracker t=MilestoneTracker.getIntel();if(t!=null)t.awardMilestone(id);}
        catch(RuntimeException ex){Global.getLogger(Laurels.class).error("Rebels: could not award "+id,ex);}
    }
}
