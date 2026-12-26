package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.input.InputEventAPI;

/**
 * The underground side of a world, full screen over the port: the colony-screen twin drawn by CouncilScreen on the
 * PlanetBackdrop. A port visit lasts only as long as this view; every order goes through WardView.act and the same
 * ledger as Intel. "Return to port" or Escape dismisses it and restores the port menu.
 */
public final class CouncilDialog implements CustomVisualDialogDelegate {
    static final String CLOSE="council:close";
    private final MarketAPI market;
    private final Runnable restore;
    private CustomPanelAPI root, page;
    private DialogCallbacks callbacks;
    private String pending;
    private boolean plans, closed;
    private final BaseCustomUIPanelPlugin events=new BaseCustomUIPanelPlugin(){
        @Override public void buttonPressed(Object id){
            // Handled on the next frame: rebuilding the page inside the button callback would remove the button
            // that is still delivering the event.
            if(pending==null&&id instanceof String key)pending=key;
        }
        // The page panel carries this plugin, so the engine advances it every frame whatever the dialog does.
        @Override public void advance(float amount){handle();}
        @Override public void processInput(java.util.List<InputEventAPI> events){
            for(InputEventAPI e:events){
                if(e.isConsumed())continue;
                if(e.isKeyDownEvent()&&e.getEventValue()==org.lwjgl.input.Keyboard.KEY_ESCAPE){e.consume();pending=CLOSE;}
            }
        }
    };

    private CouncilDialog(MarketAPI market,Runnable restore){this.market=market;this.restore=restore;}

    public static void open(InteractionDialogAPI dialog,MarketAPI m,Runnable restore){
        var settings=Global.getSettings();
        dialog.showCustomVisualDialog(settings.getScreenWidth(),settings.getScreenHeight(),new CouncilDialog(m,restore));
    }

    @Override public void init(CustomPanelAPI panel,DialogCallbacks callbacks){
        this.root=panel;this.callbacks=callbacks;
        var back=panel.createCustomPanel(panel.getPosition().getWidth(),panel.getPosition().getHeight(),new PlanetBackdrop(market));
        panel.addComponent(back).inTL(0,0);
        refresh("");
    }
    @Override public CustomUIPanelPlugin getCustomPanelPlugin(){return events;}
    @Override public float getNoiseAlpha(){return 0;}
    @Override public void advance(float amount){handle();}
    private void handle(){
        if(pending==null||closed||root==null)return;
        String key=pending;
        pending=null;
        if(CLOSE.equals(key)){close();return;}
        if("plans".equals(key)){plans=!plans;refresh("");return;}
        Underground u=Underground.player(market);
        if(u==null||!Board.contact(market)||!Rebels.target(market)){refresh("The network has suspended operations.");return;}
        String notice=Underground.paused(u)?Underground.PAUSED:WardView.act(u,key);
        if(u.work!=null)plans=false;
        refresh(notice);
    }
    @Override public void reportDismissed(int option){
        if(!closed){closed=true;restore.run();}
    }
    private void close(){
        if(closed)return;
        closed=true;
        callbacks.dismissDialog();
        restore.run();
    }
    private void refresh(String notice){
        float w=root.getPosition().getWidth(),h=root.getPosition().getHeight();
        if(page!=null)root.removeComponent(page);
        // Margins like the colony screen, which leaves room at the edges for its frame.
        float mx=Math.max(16,w*.02f), my=Math.max(14,h*.025f);
        page=root.createCustomPanel(w-2*mx,h-2*my,events);
        root.addComponent(page).inTL(mx,my);
        Underground u=Underground.player(market);
        if(u!=null&&Board.contact(market))CouncilScreen.draw(page,w-2*mx,h-2*my,market,u,notice,true,plans,events);
        else{
            var t=page.createUIElement(400,80,false);
            t.addPara("There's no answer from the network.",6);
            CouncilScreen.wide(t,"Return to port",CLOSE,300,8);
            page.addUIElement(t).inTL(0,0);
        }
    }
}
