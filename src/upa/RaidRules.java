package upa;

/**
 * Engine-free arithmetic of a raid, the same for both sides: who goes, how strong they are on Nexerelin's unit scale,
 * how many teams get through, and what it costs. The formulas and the danger table are vanilla's (MarketCMD); the
 * unit strengths are Nexerelin's (groundBattleDefs.json).
 * No Starsector or Nexerelin type may appear here; Raids reads the engine and RaidBooks moves the people and goods.
 */
final class RaidRules {
    private RaidRules(){}

    /** Fewest armed fighters a network needs before it risks a raid; the figure sabotage already used. */
    static final int CREW=20;
    /** Share of its armed fighters a network sends; the rest stay to hold it. */
    static final float SENT=1/3f;
    /**
     * Share of the garrison at one site. It defends the world, so a raid meets only the guards where it lands; the
     * government sends the same share when it raids. Taken from Sabotage, where live strikes set it.
     */
    static final float SITE=.4f;
    /** Below this effectiveness a raid fails: no team reaches its target. Vanilla's DISRUPTION_THRESHOLD. */
    static final float FAILS=.25f;
    /**
     * A network that runs itself raids only at this effectiveness or better; a player may try from FAILS. At 25% most
     * raids cost more fighters than they gained, and with the final battle on, networks bled out in peacetime
     * (SupportBand "both": median launch strength 0.48, under the 0.5 floor; 0.56 with this).
     */
    static final float CAUTION=.4f;
    /** One team per 10% effectiveness, 1 to 10. */
    static final float PER_TEAM=.1f;
    static final int MOST_TEAMS=10;
    /** Vanilla's loss rules: the cut above an even fight, the cut per team held back, and the ceiling. */
    static final float EVEN=.5f, BEST_CUT=.05f, HELD_BACK=.05f, MOST_HELD=.5f, MOST_LOST=.8f;
    /** Extra losses per recent raid, and the months over which one raid stops counting. */
    static final float PREPARED=.5f;
    static final int REMEMBERED=3;
    /** Garrison damage a rebel raid adds per point of effectiveness, and where raids alone stop adding it. */
    static final float WEAR=.1f, MOST_WEAR=.3f;
    /**
     * Share of raid damage still there a month later, so a garrison takes about three months to recover from raids.
     * Nexerelin alone would heal a third of the whole garrison a month, more than any raid can do, and monthly raids
     * would never add up to anything.
     */
    static final float UNHEALED=2/3f;
    /** Heavy weapons each need this many marines, and one crate of armaments is booked as this many kits. */
    static final int CREW_PER_WEAPON=2, KITS_PER_WEAPON=2;

    /** Vanilla's danger table: losses, and days of disruption per team. */
    enum Danger {
        MINIMAL(.02f,50),LOW(.04f,40),MEDIUM(.08f,30),HIGH(.16f,20),EXTREME(.32f,10);
        final float losses; final int days;
        Danger(float losses,int days){this.losses=losses;this.days=days;}
        Danger raise(int steps){return values()[Math.max(0,Math.min(values().length-1,ordinal()+Math.max(0,steps)))];}
    }

    /**
     * Fighting value of one militia fighter, one marine and one crewed weapon. A value is the square root of damage
     * dealt times damage survived, the same square law Muster uses, which makes a marine worth 2.6 rebels and a weapon
     * with its crew 16.
     */
    record Units(float militia,float marine,float weaponAttack,float weaponDefence){
        /** The stock Nexerelin numbers: 0.3 at 0.6 damage taken, 1, 5.5 with +25% on the attack. */
        static final Units STOCK=of(.3f,.6f,1,1,5.5f,1,1.25f,1);
        /** cramped is 1, or Nexerelin's 0.75 for heavy weapons on stations and water worlds. */
        static Units of(float rebel,float rebelTaken,float marine,float marineTaken,float heavy,float heavyTaken,float offensive,float cramped){
            return new Units(value(rebel,rebelTaken,1),value(marine,marineTaken,1),
                value(heavy,heavyTaken,offensive*cramped),value(heavy,heavyTaken,cramped));
        }
        private static float value(float strength,float taken,float attack){
            if(!(strength>0)||!(taken>0)||!(attack>0)||!Float.isFinite(strength*attack/taken))
                throw new IllegalArgumentException("Unusable unit stats: "+strength+", "+taken+", "+attack);
            return (float)(strength*Math.sqrt(attack/taken));
        }
    }

    /** The armed part of a network. marines includes the weapon crews; skill is what the average one on foot is worth, a real marine being 1. */
    record Force(int militia,int marines,int weapons,float skill){
        Force(int militia,int marines,int weapons){this(militia,marines,weapons,1);}
        /**
         * What Nexerelin adds for experience in a battle, over what it gives militia: attacking troops get its offence
         * bonus (+50%), units tagged rebel the defence one (+25%), and troops also take less damage (0.375 against
         * 0.435 before the unit's own multiplier). The square root of 1.2 x 1.16, measured in game.
         */
        static final float TROOPS=1.18f;
        int people(){return militia+marines;}
        /** The part that goes on a raid. Every weapon sent keeps its crew, so the marines are counted without them. */
        Force party(float share){
            if(!(share>0)||share>1)throw new IllegalArgumentException("Unusable raid share: "+share);
            if(share==1)return this;
            int crewed=(int)(weapons*share);
            return new Force((int)(militia*share),CREW_PER_WEAPON*crewed+(int)((marines-CREW_PER_WEAPON*weapons)*share),crewed,skill);
        }
        /**
         * The part of this force that takes the field when only n go, everyone in proportion. Exactly n people, except
         * that a force of nothing but weapon crews cannot give an odd number: then one stays home.
         */
        Force trim(int n){
            int all=people();
            if(n>=all)return this;
            if(n<=0)return new Force(0,0,0);
            int foot=marines-CREW_PER_WEAPON*weapons;
            int w=(int)((long)weapons*n/all), f=Math.min(foot,Math.min(n-CREW_PER_WEAPON*w,Math.round((float)((double)foot*n/all))));
            int m=Math.min(militia,n-CREW_PER_WEAPON*w-f), rest=n-CREW_PER_WEAPON*w-f-m;
            int more=Math.min(rest,foot-f);f+=more;rest-=more;
            while(rest>=CREW_PER_WEAPON&&w<weapons){w++;rest-=CREW_PER_WEAPON;}
            // One place left and only crews to fill it: a full crew replaces one fighter already chosen.
            if(rest==1&&w<weapons&&m+f>0){if(m>0)m--;else f--;w++;}
            return new Force(m,CREW_PER_WEAPON*w+f,w,skill);
        }
        /**
         * This force counted in rebel militia for a Nexerelin ground battle: how many of them would be worth as much on
         * the attack. A marine comes to about 3 and a crewed weapon to about 19 (see TROOPS); a raid never becomes a
         * ground battle and uses strength() alone.
         */
        int worth(Units u){return militia+Math.round(TROOPS*(strength(u,true,0)/u.militia()-militia));}
        float strength(Units u,boolean attacking,int training){
            float raw=militia*u.militia()+(marines-CREW_PER_WEAPON*weapons)*u.marine()*skill
                +weapons*(attacking?u.weaponAttack():u.weaponDefence());
            return raw*Muster.training(training);
        }
        /** Supplies that arm everyone who does not crew a weapon. */
        int supplies(int armedPerSupply){
            int n=people()-CREW_PER_WEAPON*weapons;
            return n<=0?0:(n+armedPerSupply-1)/armedPerSupply;
        }
    }

    /**
     * Who can go. Weapons first, as many as there are marines to crew them; supplies then arm the other marines and
     * after them the militia. A weapon with no crew stays in the store: a kit no longer arms one fighter. Raids,
     * sabotage and the uprising all take the field by this rule.
     */
    static Force muster(int militia,int marines,int kits,int supplies,int armedPerSupply){return muster(militia,marines,kits,supplies,armedPerSupply,1);}
    static Force muster(int militia,int marines,int kits,int supplies,int armedPerSupply,float skill){
        militia=Math.max(0,militia);marines=Math.max(0,marines);
        int weapons=Math.min(Math.max(0,kits)/KITS_PER_WEAPON,marines/CREW_PER_WEAPON);
        int crew=weapons*CREW_PER_WEAPON;
        long armed=(long)Math.max(0,supplies)*Math.max(0,armedPerSupply);
        int foot=(int)Math.min(marines-crew,armed);
        return new Force((int)Math.min(militia,armed-foot),crew+foot,weapons,skill);
    }

    /** attack / (attack + defence), 0 to 1; NaN when either side is unknown, and every caller must then do nothing. */
    static float effectiveness(float attack,float defence){
        if(!Float.isFinite(attack)||!Float.isFinite(defence)||attack<0||defence<0)return Float.NaN;
        return attack/Math.max(1,attack+defence);
    }
    static boolean works(float effectiveness){return effectiveness>=FAILS;}
    /** Teams that get through; 0 for a failed raid. */
    static int teams(float effectiveness){
        return works(effectiveness)?Math.max(1,Math.min(MOST_TEAMS,Math.round(effectiveness/PER_TEAM))):0;
    }

    /**
     * Share of a side's people lost. effectiveness is that side's own, so a defender passes 1 minus the attacker's.
     * held is teams kept in reserve; prepared comes from prepared().
     */
    static float losses(Danger danger,float hazard,float effectiveness,int held,float prepared){
        return danger==null?0:losses(danger.losses,hazard,effectiveness,held,prepared);
    }
    /** The same for a raid on several targets: risk is the danger averaged over the teams sent to each. */
    static float losses(float risk,float hazard,float effectiveness,int held,float prepared){
        if(!(risk>0)||!Float.isFinite(risk)||!Float.isFinite(effectiveness))return 0;
        float e=Math.max(0,Math.min(1,effectiveness));
        float mult=e>EVEN?BEST_CUT+(1-BEST_CUT)*(1-(e-EVEN)/(1-EVEN)):e<PER_TEAM?1+(PER_TEAM-e)/PER_TEAM:1;
        float reserve=Math.max(MOST_HELD,1-HELD_BACK*Math.max(0,held));
        float ground=Float.isFinite(hazard)&&hazard>0?hazard:1;
        return Math.min(MOST_LOST,risk*ground*mult*reserve*(1+PREPARED*Math.max(0,prepared)));
    }
    /**
     * Recent raids the other side remembers. Each counts fully in its own month and fades to nothing over REMEMBERED
     * months, so a raid every month settles at one. Turns are stored plus one; 0 means never, which is what old saves load.
     */
    static float prepared(int turn,int last,int before){return memory(turn,last)+memory(turn,before);}
    private static float memory(int turn,int stored){
        if(stored<=0||turn<stored-1)return 0;
        return Math.max(0,1-(turn-(stored-1))/(float)REMEMBERED);
    }
    /** Stability lost to a raid, on vanilla's marks. */
    static int unrest(float effectiveness){
        return effectiveness>=.79f?3:effectiveness>=.59f?2:effectiveness>=.29f?1:0;
    }
    /**
     * How much of the world's recent unrest still belongs to raids. The game heals the total one point at a time
     * without saying whose it was, so other causes are taken to heal first: raids can then never add to a share that
     * is still there, and the rest heals exactly as it would without them.
     */
    static int unrestHeld(int ours,int total){return Math.max(0,Math.min(Math.min(ours,3),total));}
    /** Points a raid adds: it lifts the raids' share to its own value and never stacks on it. */
    static int unrestAdded(float effectiveness,int held){return Math.max(0,unrest(effectiveness)-held);}
    /** Garrison damage after a raid. Damage a battle already pushed past the ceiling is kept, never healed here. */
    static float worn(float current,float added){
        float now=Float.isFinite(current)?Math.max(0,current):0;
        if(!(added>0)||!Float.isFinite(added))return now;
        return Math.max(now,Math.min(MOST_WEAR,now+added));
    }
    /** What is left of raid damage after some months. */
    static float unhealed(float worn,int months){
        if(!(worn>0)||!Float.isFinite(worn))return 0;
        return (float)(Math.min(MOST_WEAR,worn)*Math.pow(UNHEALED,Math.max(0,months)));
    }
    /** Days a target stays shut, with vanilla's reduction when it is shut already. */
    static int days(Danger danger,int teams,float already){
        if(danger==null||teams<=0)return 0;
        float d=teams*danger.days;
        return Math.round(d*d/(d+Math.max(0,Politics.fin(already))));
    }
    /** Goods one raid carries off, by vanilla's formula: a hundredth of normal stock per team, a tenth of up to two surplus units. */
    static int loot(float econUnit,int available,int surplus,int deficit,int teams){
        if(teams<=0||!(econUnit>0)||!Float.isFinite(econUnit))return 0;
        int extra=Math.max(0,Math.min(2,surplus));
        double n=Math.max(0,available-extra)*.1+extra-Math.max(0,deficit)*.1;
        // The nudge keeps a decimal that should be whole, such as 3 x 0.1 x 200, from flooring one short.
        return (int)Math.max(0,Math.floor(n*.1*econUnit*teams+1e-6));
    }
    /** NPC choice: steal when short of weapons and able to crew more, otherwise disrupt. */
    static boolean steals(int marines,int kits){
        return Math.max(0,marines)/CREW_PER_WEAPON>Math.max(0,kits)/KITS_PER_WEAPON;
    }
    /** Whole units due this month from a fractional monthly rate, so 3.5 a month pays 3 and 4 in turn. */
    static int due(int turn,double rate){
        if(!(rate>0)||!Double.isFinite(rate)||turn<1)return 0;
        return (int)Math.min(Integer.MAX_VALUE,(long)Math.floor(turn*rate+1e-6)-(long)Math.floor((turn-1)*rate+1e-6));
    }
}
