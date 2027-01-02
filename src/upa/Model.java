package upa;
import org.json.*;
final class Model {
 final JSONObject cfg;
 Model(JSONObject c)throws Exception{
    cfg=c;
    for(String k:new String[]{"movement","automatic","hq"})c.getBoolean(k);
    for(String k:"seed aidMin aidMax threshold counter rangeLY rate cooldown prep fuel size maxWars truce grace dues aidCost foundCost".split(" "))
        if(!(c.getDouble(k)>=0))throw new IllegalArgumentException(k);
    if(n("rangeLY")==0||n("rate")>1||n("size")<3||n("size")>6||n("aidMin")>n("aidMax"))throw new IllegalArgumentException("Rebels configuration");
    for(int i=0;i<5;i++)for(int k=0;k<4;k++)if(c.getJSONArray("stages").getJSONArray(i).getInt(k)<0)throw new IllegalArgumentException("Restoration cost");
 }
 /** The player's choice in the settings menu, or null where there is no menu or no such switch. Menu fills it in. */
 static java.util.function.Function<String,Boolean> menu=key->null;
 boolean on(String key){Boolean chosen=menu.apply(key);return chosen==null?cfg.optBoolean(key):chosen;}
 float n(String key){return (float)cfg.optDouble(key);}
 int cost(int i,int k){return cfg.optJSONArray("stages").optJSONArray(i).optInt(k);}
}
