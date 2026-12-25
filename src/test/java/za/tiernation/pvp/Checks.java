package za.tiernation.pvp;
import java.nio.file.*; import java.util.*;
import za.tiernation.pvp.ArenaShape.Theme;
/** Plain checks: java -cp ... za.tiernation.pvp.Checks [website address] */
public class Checks {
  static int bad, ok;
  static void is(boolean v, String what){ if(v) ok++; else { bad++; System.out.println("FAIL "+what); } }
  static boolean solid(String b){ return b!=null; }
  public static void main(String[] a) throws Exception {
    // Rank animations
    is(RankShow.of(1150,1165,3)==null&&RankShow.of(1165,1180,9)==null,"no animation in placements or inside a rank");
    is(RankShow.of(1180,1200,5).kind()==RankShow.Kind.PLACED&&RankShow.of(1150,1165,9).kind()==RankShow.Kind.RANK_UP&&RankShow.of(1165,1150,9).kind()==RankShow.Kind.DEMOTED,"placed, up, down");
    var plain=net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
    for(RankShow.Kind k:RankShow.Kind.values()){ boolean up=k!=RankShow.Kind.DEMOTED; RankShow r=k==RankShow.Kind.PLACED?new RankShow(k,"LT5","MT4",1000,1248):up?new RankShow(k,"HT4","LT3",1334,1351):new RankShow(k,"HT4","MT4",1283,1271); boolean same=true,smooth=true; int big=0; Set<String> subs=new HashSet<>();
      for(int t=0;t<=RankShow.LENGTH;t++){ if(plain.serialize(r.big(t)).length()!=k.word.length())same=false; subs.add(plain.serialize(r.small(t))); if(t>0){int step=r.at(t)-r.at(t-1); if(up?step<0:step>0)smooth=false; big=Math.max(big,Math.abs(step));} }
      String end=plain.serialize(r.small(RankShow.LENGTH));
      is(same&&plain.serialize(r.big(RankShow.LENGTH)).equals(k.word),k+" word"); is(smooth&&r.at(0)==8*Elo.RANKS.indexOf(r.from())&&r.landed(RankShow.LENGTH-20),k+" rolls one way from "+r.from()+" to "+r.to()+" and lands"); is(big<=6,k+" never jumps, biggest step "+big);
      is(end.endsWith(r.to())&&(k==RankShow.Kind.PLACED||end.startsWith(r.from())),k+" ends on the new tier: "+end); is(subs.size()>=3,k+" rolls through "+subs.size()+" frames"); is(plain.serialize(r.bar()).contains("You are now "+r.to()),"bar: "+plain.serialize(r.bar())); }
    if(!SpawnData.present()) is("WATER".equals(ArenaShape.block(Theme.LOBBY,30,-1,29))&&ArenaShape.block(Theme.LOBBY,41,ArenaShape.T1_Y+5,37)!=null&&String.valueOf(ArenaShape.block(Theme.LOBBY,0,1,44)).contains("STAIRS")&&ArenaShape.block(Theme.LOBBY,32,4,13)!=null,"spawn: canal, tower, terrace stairs and colonnade");
    // Kit layouts: items can move but never appear, vanish or double
    { Object[] kit=new Object[41]; kit[0]="sword";kit[1]="axe";kit[20]="apple";kit[39]="helmet";kit[40]="shield"; int[] l=new int[41]; Arrays.fill(l,-1); l[5]=0;l[0]=1;l[40]=20;l[30]=40; is(KitEditor.fits(kit,l),"moved layout is fine"); int[] two=l.clone(); two[6]=0; is(!KitEditor.fits(kit,two),"doubled item refused"); int[] lost=l.clone(); lost[5]=-1; is(!KitEditor.fits(kit,lost),"missing item refused"); int[] fake=l.clone(); fake[7]=9; is(!KitEditor.fits(kit,fake),"invented item refused"); int[] armor=l.clone(); armor[8]=39; is(!KitEditor.fits(kit,armor),"armor stays on"); is(!KitEditor.fits(kit,null)&&!KitEditor.fits(kit,new int[3]),"broken layout refused"); }
    { Profiles old=new Profiles(Files.writeString(Files.createTempDirectory("old").resolve("p.json"),"{\"players\":{\"00000000-0000-4000-8000-000000000001\":{\"name\":\"Old\",\"ratings\":{},\"drills\":{},\"settings\":{\"duels\":false}}},\"allowed\":{}}")); var o=old.of(UUID.fromString("00000000-0000-4000-8000-000000000001"),null); is(o.trims!=null&&o.layouts!=null&&o.ffa!=null&&o.settings().sidebar&&!o.settings().duels&&o.role==null,"older save files still load"); is(old.find("old")!=null,"find by name"); }
    // Elo
    is(Elo.after(1000,1000,true,10)==1012&&Elo.after(1000,1000,false,10)==988,"even match moves 12");
    is(Elo.after(1000,1000,true,0)==1024,"placements count double"); is(Elo.after(1900,1000,true,10)==1901,"a win always gains"); is(Elo.after(100,1500,false,10)==100,"floor");
    is(Elo.after(1000,1600,true,10)>Elo.after(1000,1200,true,10),"upsets pay more");
    for(int i=1;i<10;i++) is(Elo.seed(Elo.TIERS.get(i-1))>Elo.seed(Elo.TIERS.get(i)),"seed order"); is(Elo.seed(null)==Elo.START&&Elo.rank(Elo.START).equals("LT4")&&Elo.rank(Elo.BOTTOM).equals("LT5"),"no tier: new players start at LT4"); for(String t:Elo.TIERS) is(Elo.rank(Elo.seed(t)).equals(t),"a "+t+" starts as "+t);
    { var seen=new java.util.ArrayList<String>(); for(int e=100;e<3000;e++){String k=Elo.rank(e); if(seen.isEmpty()||!seen.get(seen.size()-1).equals(k))seen.add(k);} is(seen.equals(Elo.RANKS)&&seen.size()==15,"all 15 ranks in order"); }
    // Matchmaking
    UUID p=UUID.randomUUID(),q=UUID.randomUUID(),r=UUID.randomUUID(),s=UUID.randomUUID(); Matchmaker m=new Matchmaker();
    m.join("R:Sword",p,1000,0); m.join("R:Sword",q,1300,0); is(m.pairUp(0).size()==1,"queue is instant even 300 apart"); is(m.size("R:Sword")==0,"paired players leave");
    m.join("R:Sword",p,1000,0); m.join("R:Sword",q,1140,0); m.join("R:Sword",r,1010,0); var x=m.pairUp(0); is(x.size()==1&&Set.of(x.get(0).a(),x.get(0).b()).equals(Set.of(p,r)),"closest first"); is(m.queueOf(q)!=null,"third keeps waiting");
    m.join("C:Axe",q,0,0); is(m.size("R:Sword")==0,"one queue at a time"); m.join("C:Axe",s,2500,0); is(m.pairUp(0).size()==1,"casual ignores rating"); m.join("R:Axe",p,1,0); m.join("R:Mace",q,1,0); is(m.pairUp(99999).isEmpty(),"kits never mix");
    // Arenas
    for(Theme t:Theme.values()){ int R=ArenaShape.radius(t); boolean big=t.ordinal()<Theme.RANKED_COUNT; Set<String> names=new TreeSet<>(); boolean lava=true,flat=true,top=true;
      int W=2*(R+6)+1,o=R+6,y0=ArenaShape.MIN_Y,H=ArenaShape.MAX_Y-y0+1; String[] v=new String[W*W*H];
      for(int i=0;i<W;i++)for(int k=0;k<W;k++)for(int j=0;j<H;j++){String b=v[(i*W+k)*H+j]=ArenaShape.block(t,i-o,j+y0,k-o);if(b!=null)names.add(b);}
      for(String n:names) try{ org.bukkit.Material.valueOf(n.replaceAll("\\[.*", ""));}catch(IllegalArgumentException e){is(false,t+" bad block "+n);}
      int f=t.sword()?R-2:big?ArenaShape.FLAT-1:20;
      for(int i=0;i<W;i++)for(int k=0;k<W;k++){double d=Math.hypot(i-o,k-o);int c=(i*W+k)*H-y0;for(int j=y0;j<20;j++)if("LAVA".equals(v[c+j])&&v[c+j+1]==null)lava=false;boolean podCol=Math.abs(Math.abs(i-o)-ArenaShape.podX(t))<=4&&Math.abs(k-o)<=4; if(d<f&&!podCol){if(v[c]==null)flat=false;for(int j=1;j<=(big?25:20);j++)if(v[c+j]!=null)flat=false;}}
      is(lava,t+" lava is covered"); if(t!=Theme.LOBBY&&!t.grass()) is(flat,t+" fighting floor flat, solid and open");
      if(big&&!ArenaShape.gated(t)) for(int sd=-1;sd<=1;sd+=2)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){int c=((sd*ArenaShape.podX(t)+dx+o)*W+dz+o)*H-y0;
        if(!(ArenaShape.FLOOR_BLOCK.equals(v[c+ArenaShape.POD_Y])&&ArenaShape.isDropFloor(t,sd*ArenaShape.podX(t)+dx,ArenaShape.POD_Y,dz)))top=false;for(int j=t.grass()?6:1;j<ArenaShape.POD_Y;j++)if(v[c+j]!=null)top=false;for(int j=1;j<3;j++)if(v[c+ArenaShape.POD_Y+j]!=null)top=false;}
      boolean dry=true; for(int i=1;i<W-1;i++)for(int k=1;k<W-1;k++)for(int j=1;j<H;j++) if("WATER".equals(v[(i*W+k)*H+j])) for(int[] g:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) if(v[((i+g[0])*W+k+g[1])*H+j]==null||v[(i*W+k)*H+j-1]==null) dry=false; is(dry,t+" water stays in its basin");
      if(t==Theme.LOBBY&&!SpawnData.present()){ int c=((0+o)*W+(-25)+o)*H-y0; is(v[c]!=null&&v[c+1]==null&&v[c+2]==null,"lobby spawn is on the ground and free"); for(int sd=-1;sd<=1;sd+=2) for(int q9=3;q9<=8;q9++){ int c2=((sd*ArenaShape.PORTAL_X+o)*W+q9+o)*H-y0; if(q9<8) is(v[c2]!=null&&v[c2+1]==null&&v[c2+2]==null,"path to portal "+sd+" "+q9); } for(int sd=-1;sd<=1;sd+=2){int c3=((sd*12+o)*W+5+o)*H-y0; is(v[c3+2]!=null&&v[c3+3]==null&&v[c3+4]==null,"host stands free on its pedestal");} }
      is(top,t+" clear drop from room to floor");
      // Nobody can walk, swim or fly out below the ceiling: flood through air from the middle, and from inside a drop room.
      if(t==Theme.MUSHROOM||t==Theme.GRASSLAND) is(!escapesSideways(v,W,H,o,y0,0,2,0,R+4),t+" sealed sideways (falling off the outside sends you back)"); else if(!(t==Theme.LOBBY&&SpawnData.present())) is(!escapes(v,W,H,o,y0,0,2,t==Theme.LOBBY?-25:0,R+4,t),t+" sealed"); // the hand-built spawn is a floating island: falling off sends you back if(big&&!ArenaShape.gated(t)) is(size(v,W,H,o,y0,ArenaShape.podX(t),ArenaShape.POD_Y+2,0)==3*3*4,t+" drop room sealed");
      if(ArenaShape.gated(t)) for(int sd=-1;sd<=1;sd+=2){ int gx=sd*ArenaShape.GATE_ROOM_X; boolean free=ArenaShape.block(t,gx,ArenaShape.GATE_ROOM_Y,0)==null&&ArenaShape.block(t,gx,ArenaShape.GATE_ROOM_Y+1,0)==null&&ArenaShape.block(t,gx,ArenaShape.GATE_ROOM_Y-1,0)!=null; boolean shut=true; for(int gz=ArenaShape.GATE_Z0;gz<=ArenaShape.GATE_Z1;gz++)for(int gy=ArenaShape.GATE_Y0;gy<=ArenaShape.GATE_Y1;gy++) if(!String.valueOf(ArenaShape.block(t,sd*ArenaShape.GATE_X,gy,gz)).startsWith("BARRIER")) shut=false; is(free&&shut,t+" gate room "+sd+": room to stand, gate shut"); }
      System.out.println(t.title+": "+names.size()+" block types");
    }
    { boolean step=true; int hi=0; for(int gx=-95;gx<95;gx++)for(int gz=-95;gz<95;gz++){ if(Math.hypot(gx,gz)>94||Math.abs(Math.abs(gx)-ArenaShape.POD_X)<=6&&Math.abs(gz)<=6||Math.hypot(gx-ArenaShape.SUMMIT[0],gz-ArenaShape.SUMMIT[1])<12)continue; int g=ArenaShape.ground(Theme.STADIUM,gx,gz); hi=Math.max(hi,g); if(Math.abs(g-ArenaShape.ground(Theme.STADIUM,gx+1,gz))>1||Math.abs(g-ArenaShape.ground(Theme.STADIUM,gx,gz+1))>1)step=false; }
      is(step&&hi>=10&&hi<=18,"Contour Stadium: one-block contour steps everywhere, hill "+hi+" high"); is(ArenaShape.stadiumHeight(ArenaShape.POD_X,0)<=4&&ArenaShape.stadiumHeight(-ArenaShape.POD_X,0)<=4,"Contour Stadium: low under the drop rooms"); }
    // Kits: every layout fills exactly 41 slots, and the names are exactly the website's gamemodes
    for(var k:Kits.MODES.values()) try{ int n=0; for(String i:Kits.slots(k.layout())) if(i!=null){ n++; String b=i.split(":")[0].split("\\*")[0]; if(!b.startsWith("@")&&!Set.of("turtle2","strength2","speed2","speed1long","fire","heal2","regen","wind","harm_arrow","slow_arrow","slowfall_arrow","poison","slow","weak").contains(b)) org.bukkit.Material.valueOf(b.toUpperCase()); } is(n>=5||k.name().equals("Sumo")||k.name().equals("Spleef"),k.name()+" has items"); is(k.name().equals(Kits.find(Kits.id(k.name()))),k.name()+" can be typed"); }catch(Exception e){ is(false,k.name()+": "+e.getMessage()); }
    if(a.length>1){ var site=Files.readString(Path.of(a[1])); var list=new ArrayList<String>(); var q1=java.util.regex.Pattern.compile("const MODES = \\[(.*?)\\]",java.util.regex.Pattern.DOTALL).matcher(site); q1.find(); var q2=java.util.regex.Pattern.compile("'([^']+)'").matcher(q1.group(1)); while(q2.find())list.add(q2.group(1)); is(Kits.MODES.keySet().containsAll(list)&&Kits.MODES.keySet().stream().filter(k->!list.contains(k)).allMatch(k->Kits.mode(k).sub()),"every gamemode on the site has a kit (extra ones are sub tiers): "+list); System.out.println(list.size()+" gamemodes on the site, "+Kits.MODES.size()+" kits"); }
    for(Theme t:Theme.values()) if(t.grass()&&t!=Theme.STADIUM&&t!=Theme.ROYAL&&t!=Theme.CASTLE&&t!=Theme.HQ&&t!=Theme.MUSHROOM&&t!=Theme.GRASSLAND){ int lo=99,hi=-1; boolean step=true; for(int gx=-80;gx<80;gx++)for(int gz=-80;gz<80;gz++){ if(Math.hypot(gx,gz)>78||Math.abs(Math.abs(gx)-ArenaShape.POD_X)<=6&&Math.abs(gz)<=6)continue; int g=ArenaShape.ground(t,gx,gz); lo=Math.min(lo,g);hi=Math.max(hi,g); if(Math.abs(g-ArenaShape.ground(t,gx+1,gz))>1)step=false; } is(hi-lo>=2&&hi-lo<=4&&step,t+" slightly bumpy: "+lo+" to "+hi+" steps ok "+step); System.out.println(t.title+" bumps "+lo+"-"+hi); }
    // Slots map to themselves everywhere inside an arena
    boolean slots=true; for(int n=0;n<=65;n++)for(int d=-104;d<=104;d+=26)if(ArenaWorld.slotAt(ArenaWorld.centreX(n)+d,ArenaWorld.centreZ(n)-d)!=n)slots=false; is(slots,"slot lookup");
    // Saved data survives a restart, broken data is refused
    Path dir=Files.createTempDirectory("tn"),file=dir.resolve("players.json"); Profiles pr=new Profiles(file); var ra=pr.rating(p,"Juan","Sword","HT3"); is(ra.elo==1490,"seeded from HT3"); ra.elo=1500;ra.wins=1; pr.allowed().put(p,"Juan");
    is(pr.drill(p,"Juan","AIM:1",20)==2&&pr.drill(p,"Juan","AIM:1",10)==0&&pr.drill(p,"Juan","AIM:1",25)==2,"drill bests"); pr.save().run(); is(pr.save()==null,"nothing to save twice");
    Profiles b=new Profiles(file); is(b.rating(p,"Juan","Sword","HT1").elo==1500,"seed ignored after a match"); is(b.allowed().containsKey(p)&&b.top("Sword",5).size()==1,"reloaded");
    Files.writeString(file,"{broken"); boolean threw=false; try{new Profiles(file);}catch(Exception e){threw=true;} is(threw,"broken file refused");
    // Insight model: learns tiers from skills (here tier ~ accuracy and trades), predicts in order, survives missing skills
    { InsightModel im=new InsightModel(null,null); java.util.Random rnd=new java.util.Random(7);
      for(int i=0;i<80;i++){ double t=rnd.nextInt(15); java.util.Map<String,Double> f=new java.util.HashMap<>(); f.put("acc",Math.min(1,t/14*0.8+0.1+rnd.nextGaussian()*0.05)); f.put("trade",Math.min(1,Math.max(0,t/14+rnd.nextGaussian()*0.08))); f.put("crit",0.5+rnd.nextGaussian()*0.1); f.put("rounds",0.5); im.addLive("Sword",t,f); }
      double lo=im.predict("Sword",java.util.Map.of("acc",0.15,"trade",0.1)), hi=im.predict("Sword",java.util.Map.of("acc",0.85,"trade",0.95)), mid=im.predict("Sword",java.util.Map.of("acc",0.5));
      is(lo<4&&hi>10&&mid>lo&&mid<hi&&im.fit("Sword").rmse()<2.5&&im.trust("Sword")>0.5,"insight model learns tiers ("+String.format("%.1f %.1f %.1f",lo,mid,hi)+")");
      var sf=im.fit("Sword"); is(!Double.isNaN(sf.cv())&&sf.cv()<2.5&&sf.within1()>0.5&&sf.b()>=0.9,"insight model is checked on unseen players ("+String.format("cv %.2f, within one %.0f%%, stretch %.2f, ridge %.2f",sf.cv(),sf.within1()*100,sf.b(),sf.lambda())+")");
      is(Double.isNaN(new InsightModel(null,null).predict("Axe",java.util.Map.of("acc",0.5))),"no model without samples");
      is(HidePasswords.secret("Bob issued server command: /login hunter2")&&HidePasswords.secret("Bob issued server command: /L hunter2")&&HidePasswords.secret("Bob issued server command: /register a a")&&HidePasswords.secret("Bob issued server command: /reg a a")&&HidePasswords.secret("Bob issued server command: /changepassword a b")&&HidePasswords.secret("Bob issued server command: /tiernationpvp:login x"),"password commands are kept out of the log");
      is(!HidePasswords.secret("Bob issued server command: /leave")&&!HidePasswords.secret("Bob issued server command: /lobby")&&!HidePasswords.secret("Bob issued server command: /restart")&&!HidePasswords.secret("Bob joined the game"),"other commands still show in the log");
      { double ga=Insight.gameLevel(12,0.8,0.3,1.0,2,6,0), gb=Insight.gameLevel(12,0.8,0.3,1.0,2,-1,0), gc=Insight.gameLevel(3,0.3,0.7,0.0,11,-1,0), gd=Insight.gameLevel(8,0.55,0.45,0.6,8,8,0);
        is(Math.round(ga)>=6&&Math.round(ga)<=7&&gb<=7.01&&gc>=6&&gc<=11&&Math.round(gd)>=8&&Math.round(gd)<=9,"insight compares both tiers: LT3 beats HT5 3-0 reads "+Insight.tierFor(ga)+" (untested "+Insight.tierFor(gb)+"), losing 0-3 to LT2 reads "+Insight.tierFor(gc)); }
      { double gu=Insight.gameLevel(12,0.85,0.25,1.0,-1,-1,0), ge=Insight.gameLevel(12,0.85,0.25,1.0,Insight.UNKNOWN_OPP,2,-1,0);
        is(gu<=5.01&&ge<=5.01&&gu>=3,"winning 3-0 against an unknown player reads at most HT4, not tier 2 ("+Insight.tierFor(gu)+")"); }
      { // the match model: in fake matches, better accuracy and combos win; it should learn that from results alone, and not from noise
        java.util.Random dmR=new java.util.Random(3); java.util.List<DuelModel.Duel> ds=new java.util.ArrayList<>();
        for(int n=0;n<300;n++){ java.util.Map<String,Double> fa=new java.util.HashMap<>(), fb=new java.util.HashMap<>(); for(String k:DuelModel.SKILLS){fa.put(k,dmR.nextDouble());fb.put(k,dmR.nextDouble());}
          double edge=2.5*(fa.get("acc")-fb.get("acc"))+1.5*(fa.get("combo")-fb.get("combo")); double dmP=1/(1+Math.exp(-edge)); int won=0; for(int dmI=0;dmI<5;dmI++) if(dmR.nextDouble()<dmP) won++;
          ds.add(new DuelModel.Duel("Sword","a"+n,"b"+n,fa,fb,won/5.0,5,n)); }
        DuelModel.Fit df=DuelModel.solve(ds); int ia=DuelModel.SKILLS.indexOf("acc"), ic=DuelModel.SKILLS.indexOf("combo"), ip=DuelModel.SKILLS.indexOf("pot");
        is(df!=null&&df.acc()>0.62&&df.w()[ia]>df.w()[ip]+0.5&&df.w()[ic]>Math.abs(df.w()[ip]),"match model learns which skills win: picks the better player "+(df==null?"-":Math.round(df.acc()*100)+"%")+" of the time");
        java.util.List<DuelModel.Duel> noise=new java.util.ArrayList<>(); for(var d:ds) noise.add(new DuelModel.Duel("Sword",d.a,d.b,d.fa,d.fb,dmR.nextInt(6)/5.0,5,0));
        DuelModel.Fit nf=DuelModel.solve(noise); is(nf!=null&&nf.acc()<0.62,"match model doesn't trust random results ("+(nf==null?"-":Math.round(nf.acc()*100)+"%")+")"); }
      // opponent strength: same stats against a stronger opponent should read as a higher tier once the model learns it
      { InsightModel om=new InsightModel(null,null); java.util.Random r2=new java.util.Random(11);
        for(int i=0;i<160;i++){ double t=r2.nextInt(15), o=Math.max(0,Math.min(14,t+r2.nextGaussian()*3)); double edge=(t-o)/14; java.util.Map<String,Double> f=new java.util.HashMap<>(); f.put("trade",Math.max(0,Math.min(1,0.5+edge*1.2+r2.nextGaussian()*0.05))); f.put("acc",Math.max(0,Math.min(1,0.45+edge+r2.nextGaussian()*0.05))); f.put("opp",o/14); om.addLive("Axe",t,f,"p"+(i%40)); }
        double weak=om.predict("Axe",java.util.Map.of("trade",0.6,"acc",0.55,"opp",3/14.0)), strong=om.predict("Axe",java.util.Map.of("trade",0.6,"acc",0.55,"opp",11/14.0));
        is(strong>weak+4,"insight weighs opponent strength ("+String.format("%.1f vs %.1f",weak,strong)+")"); }
      var json=new java.io.ByteArrayInputStream("[{\"kit\":\"Mace\",\"tier\":12,\"weight\":0.5,\"f\":{\"acc\":0.8}},{\"kit\":null,\"tier\":3}]".getBytes()); is(new InsightModel(null,json).videoCount(null)==1,"video samples load, bad ones skipped"); }
    is(Elo.performance(8,6,true)>1.25&&Elo.performance(8,6,false)<0.75&&Elo.performance(4,6,true)<0.75&&Elo.performance(Double.NaN,6,true)==1&&Elo.performance(20,0,true)==1.6,"insight scales Elo by performance");
    // Knockback sync: a player 0.4 above the ground falling at 0.3/tick lands within 2 ticks; one 5 up does not; standing still a block up takes ~4 ticks
    is(NetSync.fallsTo(65.4,-0.3,65.0,2)&&!NetSync.fallsTo(70,-0.3,65,2)&&!NetSync.fallsTo(66,0,65,3)&&NetSync.fallsTo(66,0,65,5),"knockback sync fall prediction");
    // Website feed
    var odd=TierFeed.parse("{\"players\":[{\"name\":\"<bad>\",\"uuids\":[],\"tiers\":{}},{\"name\":\"Ok_1\",\"uuids\":[\"069a79f444e94726a5befca90e38aaf5\"],\"tiers\":{\"Sword\":\"LT3\",\"Axe\":\"HT2\",\"Mace\":\"nope\"},\"retiredAll\":false,\"retiredModes\":[\"Axe\"]},5]}");
    is(odd.size()==1&&odd.get(0).tiers().size()==2&&TierFeed.best(odd.get(0),null).getValue().equals("HT2")&&TierFeed.best(odd.get(0),"Sword").getValue().equals("LT3")&&TierFeed.best(odd.get(0),"Mace")==null,"odd entries skipped");
    TierFeed dead=new TierFeed("http://127.0.0.1:9",dir.resolve("x.json")); is(!dead.refresh()&&dead.problem!=null,"website down is handled");
    if(a.length>0){ TierFeed feed=new TierFeed(a[0],dir.resolve("c.json")); is(feed.refresh(),"live feed: "+feed.problem); System.out.println("feed: "+feed.size()+" linked players"); TierFeed again=new TierFeed("http://127.0.0.1:9",dir.resolve("c.json")); again.loadCache(); is(again.size()==feed.size()&&feed.size()>0,"cache works when the site is down"); }
    System.out.println(ok+" passed, "+bad+" failed"); System.exit(bad==0?0:1);
  }
  static int size(String[] v,int W,int H,int o,int y0,int x,int y,int z){return flood(v,W,H,o,y0,x,y,z,1e9)[0];}
  static boolean escapesSideways(String[] v,int W,int H,int o,int y0,int x,int y,int z,double lim){ boolean[] seen=new boolean[v.length];ArrayDeque<int[]> q=new ArrayDeque<>();q.add(new int[]{x,y,z});seen[((x+o)*W+z+o)*H+y-y0]=true;int[][] D={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    while(!q.isEmpty()){int[] c=q.poll();if(Math.hypot(c[0],c[2])>lim)return true;for(int[] d:D){int i=c[0]+d[0]+o,j=c[1]+d[1]-y0,k=c[2]+d[2]+o;if(i<0||k<0||j<0||i>=W||k>=W||j>=H)continue;int id=(i*W+k)*H+j;if(!seen[id]&&v[id]==null){seen[id]=true;q.add(new int[]{c[0]+d[0],c[1]+d[1],c[2]+d[2]});}}}return false;}
  static boolean escapes(String[] v,int W,int H,int o,int y0,int x,int y,int z,double lim,Theme t){return flood(v,W,H,o,y0,x,y,z,lim)[1]==1;}
  static int[] flood(String[] v,int W,int H,int o,int y0,int x,int y,int z,double lim){ boolean[] seen=new boolean[v.length];ArrayDeque<int[]> q=new ArrayDeque<>();q.add(new int[]{x,y,z});int n=0,out=0;seen[((x+o)*W+z+o)*H+y-y0]=true;int[][] D={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    while(!q.isEmpty()){int[] c=q.poll();n++;if(Math.hypot(c[0],c[2])>lim||c[1]<=y0)out=1;for(int[] d:D){int i=c[0]+d[0]+o,j=c[1]+d[1]-y0,k=c[2]+d[2]+o;if(i<0||k<0||j<0||i>=W||k>=W||j>=H)continue;int id=(i*W+k)*H+j;if(!seen[id]&&v[id]==null){seen[id]=true;q.add(new int[]{c[0]+d[0],c[1]+d[1],c[2]+d[2]});}}}return new int[]{n,out};}
}
