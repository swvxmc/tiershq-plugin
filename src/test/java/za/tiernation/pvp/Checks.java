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
    for(RankShow.Kind k:RankShow.Kind.values()){ boolean up=k!=RankShow.Kind.DEMOTED; RankShow r=k==RankShow.Kind.PLACED?new RankShow(k,"LT5","MT4",1000,1248):up?new RankShow(k,"HT4","LT3",1334,1351):new RankShow(k,"HT4","MT4",1283,1271); boolean same=true,smooth=true; int big=0;
      for(int t=0;t<=RankShow.LENGTH;t++){ if(plain.serialize(r.big(t)).length()!=k.word.length())same=false; if(t>0){int step=r.at(t)-r.at(t-1); if(up?step<0:step>0)smooth=false; big=Math.max(big,Math.abs(step));} }
      is(same&&plain.serialize(r.big(RankShow.LENGTH)).equals(k.word),k+" word"); is(smooth&&r.at(0)==8*Elo.RANKS.indexOf(r.from())&&r.at(RankShow.LENGTH)==8*Elo.RANKS.indexOf(r.to())&&r.landed(RankShow.LENGTH-20),k+" scrolls one way from "+r.from()+" to "+r.to()+" and lands"); is(big<=6,k+" never jumps, biggest step "+big); is(plain.serialize(r.small(RankShow.LENGTH)).endsWith(r.elo()+" Elo"),k+" ends on the new Elo: "+plain.serialize(r.small(RankShow.LENGTH))); }
    // Texture pack: every picture the plugin can ask for is in it, and every picture has its file
    { var zip=new java.util.zip.ZipInputStream(Files.newInputStream(Path.of("src/main/resources/pack.zip"))); var files=new HashMap<String,byte[]>(); for(var e=zip.getNextEntry();e!=null;e=zip.getNextEntry())files.put(e.getName(),zip.readAllBytes());
      var lang=com.google.gson.JsonParser.parseString(new String(files.get("assets/tiernation/lang/en_us.json"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject(); boolean all=true; for(Role r:Role.values())all&=lang.has("tn.role."+r.id()); for(String t:Elo.RANKS)all&=lang.has("tn.tier."+t); for(String t:Elo.TIERS)all&=lang.has("tn.tier."+t); for(int i=0;i<=14*8+15;i++)all&=lang.has("tn.reel."+i); for(int i=0;i<10;i++)all&=lang.has("tn.d."+i); is(all&&lang.has("tn.elo"),"pack has every picture");
      String chars=""; boolean there=true; for(var x:com.google.gson.JsonParser.parseString(new String(files.get("assets/minecraft/font/default.json"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers")){var o=x.getAsJsonObject(); there&=files.containsKey("assets/tiernation/textures/"+o.get("file").getAsString().substring(11)); int w=0; for(var c:o.getAsJsonArray("chars")){chars+=c.getAsString(); there&=w==0||w==c.getAsString().length(); w=c.getAsString().length();} there&=o.get("ascent").getAsInt()<=o.get("height").getAsInt();}
      for(var x:lang.entrySet())there&=chars.contains(x.getValue().getAsString()); is(there,"pack font matches its pictures"); }
    // Kit layouts: items can move but never appear, vanish or double
    { Object[] kit=new Object[41]; kit[0]="sword";kit[1]="axe";kit[20]="apple";kit[39]="helmet";kit[40]="shield"; int[] l=new int[41]; Arrays.fill(l,-1); l[5]=0;l[0]=1;l[40]=20;l[30]=40; is(KitEditor.fits(kit,l),"moved layout is fine"); int[] two=l.clone(); two[6]=0; is(!KitEditor.fits(kit,two),"doubled item refused"); int[] lost=l.clone(); lost[5]=-1; is(!KitEditor.fits(kit,lost),"missing item refused"); int[] fake=l.clone(); fake[7]=9; is(!KitEditor.fits(kit,fake),"invented item refused"); int[] armor=l.clone(); armor[8]=39; is(!KitEditor.fits(kit,armor),"armor stays on"); is(!KitEditor.fits(kit,null)&&!KitEditor.fits(kit,new int[3]),"broken layout refused"); }
    { Profiles old=new Profiles(Files.writeString(Files.createTempDirectory("old").resolve("p.json"),"{\"players\":{\"00000000-0000-4000-8000-000000000001\":{\"name\":\"Old\",\"ratings\":{},\"drills\":{},\"settings\":{\"duels\":false}}},\"allowed\":{}}")); var o=old.of(UUID.fromString("00000000-0000-4000-8000-000000000001"),null); is(o.trims!=null&&o.layouts!=null&&o.ffa!=null&&o.settings().sidebar&&!o.settings().duels&&o.role==null,"older save files still load"); is(old.find("old")!=null,"find by name"); }
    // Elo
    is(Elo.after(1000,1000,true,10)==1012&&Elo.after(1000,1000,false,10)==988,"even match moves 12");
    is(Elo.after(1000,1000,true,0)==1024,"placements count double"); is(Elo.after(1900,1000,true,10)==1901,"a win always gains"); is(Elo.after(100,1500,false,10)==100,"floor");
    is(Elo.after(1000,1600,true,10)>Elo.after(1000,1200,true,10),"upsets pay more");
    for(int i=1;i<10;i++) is(Elo.seed(Elo.TIERS.get(i-1))>Elo.seed(Elo.TIERS.get(i)),"seed order"); is(Elo.seed(null)==1000&&Elo.rank(1000).equals("LT5"),"no tier"); for(String t:Elo.TIERS) is(Elo.rank(Elo.seed(t)).equals(t),"a "+t+" starts as "+t);
    { var seen=new java.util.ArrayList<String>(); for(int e=100;e<3000;e++){String k=Elo.rank(e); if(seen.isEmpty()||!seen.get(seen.size()-1).equals(k))seen.add(k);} is(seen.equals(Elo.RANKS)&&seen.size()==15,"all 15 ranks in order"); }
    // Matchmaking
    UUID p=UUID.randomUUID(),q=UUID.randomUUID(),r=UUID.randomUUID(),s=UUID.randomUUID(); Matchmaker m=new Matchmaker();
    m.join("R:Sword",p,1000,0); m.join("R:Sword",q,1300,0); is(m.pairUp(1000).isEmpty(),"300 apart waits"); is(m.pairUp(16000).size()==1,"window grows"); is(m.size("R:Sword")==0,"paired players leave");
    m.join("R:Sword",p,1000,0); m.join("R:Sword",q,1140,0); m.join("R:Sword",r,1010,0); var x=m.pairUp(0); is(x.size()==1&&Set.of(x.get(0).a(),x.get(0).b()).equals(Set.of(p,r)),"closest first"); is(m.queueOf(q)!=null,"third keeps waiting");
    m.join("C:Axe",q,0,0); is(m.size("R:Sword")==0,"one queue at a time"); m.join("C:Axe",s,2500,0); is(m.pairUp(0).size()==1,"casual ignores rating"); m.join("R:Axe",p,1,0); m.join("R:Mace",q,1,0); is(m.pairUp(99999).isEmpty(),"kits never mix");
    // Arenas
    for(Theme t:Theme.values()){ int R=ArenaShape.radius(t); boolean big=t.ordinal()<Theme.RANKED_COUNT; Set<String> names=new TreeSet<>(); boolean lava=true,flat=true,top=true;
      int W=2*(R+6)+1,o=R+6,y0=ArenaShape.MIN_Y,H=ArenaShape.MAX_Y-y0+1; String[] v=new String[W*W*H];
      for(int i=0;i<W;i++)for(int k=0;k<W;k++)for(int j=0;j<H;j++){String b=v[(i*W+k)*H+j]=ArenaShape.block(t,i-o,j+y0,k-o);if(b!=null)names.add(b);}
      for(String n:names) try{ org.bukkit.Material.valueOf(n);}catch(IllegalArgumentException e){is(false,t+" bad block "+n);}
      int f=big?ArenaShape.FLAT-1:20;
      for(int i=0;i<W;i++)for(int k=0;k<W;k++){double d=Math.hypot(i-o,k-o);int c=(i*W+k)*H-y0;for(int j=y0;j<20;j++)if("LAVA".equals(v[c+j])&&v[c+j+1]==null)lava=false;if(d<f){if(v[c]==null)flat=false;for(int j=1;j<=(big?25:20);j++)if(v[c+j]!=null)flat=false;}}
      is(lava,t+" lava is covered"); if(t!=Theme.LOBBY&&!t.grass()) is(flat,t+" fighting floor flat, solid and open");
      if(big) for(int sd=-1;sd<=1;sd+=2)for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){int c=((sd*ArenaShape.POD_X+dx+o)*W+dz+o)*H-y0;
        if(!(v[c+ArenaShape.POD_Y].endsWith("STAINED_GLASS")&&ArenaShape.isDropFloor(sd*ArenaShape.POD_X+dx,ArenaShape.POD_Y,dz)))top=false;for(int j=t.grass()?6:1;j<ArenaShape.POD_Y;j++)if(v[c+j]!=null)top=false;for(int j=1;j<5;j++)if(v[c+ArenaShape.POD_Y+j]!=null)top=false;}
      boolean dry=true; for(int i=1;i<W-1;i++)for(int k=1;k<W-1;k++)for(int j=1;j<H;j++) if("WATER".equals(v[(i*W+k)*H+j])) for(int[] g:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) if(v[((i+g[0])*W+k+g[1])*H+j]==null||v[(i*W+k)*H+j-1]==null) dry=false; is(dry,t+" water stays in its basin");
      if(t==Theme.LOBBY){ int c=((0+o)*W+(-25)+o)*H-y0; is(v[c]!=null&&v[c+1]==null&&v[c+2]==null,"lobby spawn is on the ground and free"); for(int sd=-1;sd<=1;sd+=2) for(int q9=3;q9<=8;q9++){ int c2=((sd*ArenaShape.PORTAL_X+o)*W+q9+o)*H-y0; if(q9<8) is(v[c2]!=null&&v[c2+1]==null&&v[c2+2]==null,"path to portal "+sd+" "+q9); } for(int sd=-1;sd<=1;sd+=2){int c3=((sd*12+o)*W+5+o)*H-y0; is(v[c3]!=null&&v[c3+1]==null&&v[c3+2]==null,"host stands free");} }
      is(top,t+" clear drop from room to floor");
      // Nobody can walk, swim or fly out below the ceiling: flood through air from the middle, and from inside a drop room.
      is(!escapes(v,W,H,o,y0,0,2,t==Theme.LOBBY?-25:0,R+4,t),t+" sealed"); if(big) is(size(v,W,H,o,y0,ArenaShape.POD_X,ArenaShape.POD_Y+2,0)==5*5*5,t+" drop room sealed");
      System.out.println(t.title+": "+names.size()+" block types");
    }
    // Kits: every layout fills exactly 41 slots, and the names are exactly the website's gamemodes
    for(var k:Kits.MODES.values()) try{ int n=0; for(String i:Kits.slots(k.layout())) if(i!=null){ n++; String b=i.split(":")[0].split("\\*")[0]; if(!b.startsWith("@")&&!Set.of("strength2","speed2","speed1long","fire","heal2","regen","wind","harm_arrow","slow_arrow","slowfall_arrow").contains(b)) org.bukkit.Material.valueOf(b.toUpperCase()); } is(n>=5,k.name()+" has items"); is(k.name().equals(Kits.find(Kits.id(k.name()))),k.name()+" can be typed"); }catch(Exception e){ is(false,k.name()+": "+e.getMessage()); }
    if(a.length>1){ var site=Files.readString(Path.of(a[1])); var list=new ArrayList<String>(); var q1=java.util.regex.Pattern.compile("const MODES = \\[(.*?)\\]",java.util.regex.Pattern.DOTALL).matcher(site); q1.find(); var q2=java.util.regex.Pattern.compile("'([^']+)'").matcher(q1.group(1)); while(q2.find())list.add(q2.group(1)); is(new TreeSet<>(list).equals(new TreeSet<>(Kits.MODES.keySet())),"kits match the site: "+list); System.out.println(list.size()+" gamemodes on the site, "+Kits.MODES.size()+" kits"); }
    for(Theme t:Theme.values()) if(t.grass()){ int lo=99,hi=-1; boolean step=true; for(int gx=-80;gx<80;gx++)for(int gz=-80;gz<80;gz++){ if(Math.hypot(gx,gz)>78)continue; int g=ArenaShape.ground(t,gx,gz); lo=Math.min(lo,g);hi=Math.max(hi,g); if(Math.abs(g-ArenaShape.ground(t,gx+1,gz))>1)step=false; } is(hi-lo>=2&&hi-lo<=4&&step,t+" slightly bumpy: "+lo+" to "+hi+" steps ok "+step); System.out.println(t.title+" bumps "+lo+"-"+hi); }
    // Slots map to themselves everywhere inside an arena
    boolean slots=true; for(int n=0;n<=65;n++)for(int d=-104;d<=104;d+=26)if(ArenaWorld.slotAt(ArenaWorld.centreX(n)+d,ArenaWorld.centreZ(n)-d)!=n)slots=false; is(slots,"slot lookup");
    // Saved data survives a restart, broken data is refused
    Path dir=Files.createTempDirectory("tn"),file=dir.resolve("players.json"); Profiles pr=new Profiles(file); var ra=pr.rating(p,"Juan","Sword","HT3"); is(ra.elo==1490,"seeded from HT3"); ra.elo=1500;ra.wins=1; pr.allowed().put(p,"Juan");
    is(pr.drill(p,"Juan","AIM:1",20)==2&&pr.drill(p,"Juan","AIM:1",10)==0&&pr.drill(p,"Juan","AIM:1",25)==2,"drill bests"); pr.save().run(); is(pr.save()==null,"nothing to save twice");
    Profiles b=new Profiles(file); is(b.rating(p,"Juan","Sword","HT1").elo==1500,"seed ignored after a match"); is(b.allowed().containsKey(p)&&b.top("Sword",5).size()==1,"reloaded");
    Files.writeString(file,"{broken"); boolean threw=false; try{new Profiles(file);}catch(Exception e){threw=true;} is(threw,"broken file refused");
    // Website feed
    var odd=TierFeed.parse("{\"players\":[{\"name\":\"<bad>\",\"uuids\":[],\"tiers\":{}},{\"name\":\"Ok_1\",\"uuids\":[\"069a79f444e94726a5befca90e38aaf5\"],\"tiers\":{\"Sword\":\"LT3\",\"Axe\":\"HT2\",\"Mace\":\"nope\"},\"retiredAll\":false,\"retiredModes\":[\"Axe\"]},5]}");
    is(odd.size()==1&&odd.get(0).tiers().size()==2&&TierFeed.best(odd.get(0),null).getValue().equals("HT2")&&TierFeed.best(odd.get(0),"Sword").getValue().equals("LT3")&&TierFeed.best(odd.get(0),"Mace")==null,"odd entries skipped");
    TierFeed dead=new TierFeed("http://127.0.0.1:9",dir.resolve("x.json")); is(!dead.refresh()&&dead.problem!=null,"website down is handled");
    if(a.length>0){ TierFeed feed=new TierFeed(a[0],dir.resolve("c.json")); is(feed.refresh(),"live feed: "+feed.problem); System.out.println("feed: "+feed.size()+" linked players"); TierFeed again=new TierFeed("http://127.0.0.1:9",dir.resolve("c.json")); again.loadCache(); is(again.size()==feed.size()&&feed.size()>0,"cache works when the site is down"); }
    System.out.println(ok+" passed, "+bad+" failed"); System.exit(bad==0?0:1);
  }
  static int size(String[] v,int W,int H,int o,int y0,int x,int y,int z){return flood(v,W,H,o,y0,x,y,z,1e9)[0];}
  static boolean escapes(String[] v,int W,int H,int o,int y0,int x,int y,int z,double lim,Theme t){return flood(v,W,H,o,y0,x,y,z,lim)[1]==1;}
  static int[] flood(String[] v,int W,int H,int o,int y0,int x,int y,int z,double lim){ boolean[] seen=new boolean[v.length];ArrayDeque<int[]> q=new ArrayDeque<>();q.add(new int[]{x,y,z});int n=0,out=0;seen[((x+o)*W+z+o)*H+y-y0]=true;int[][] D={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    while(!q.isEmpty()){int[] c=q.poll();n++;if(Math.hypot(c[0],c[2])>lim||c[1]<=y0)out=1;for(int[] d:D){int i=c[0]+d[0]+o,j=c[1]+d[1]-y0,k=c[2]+d[2]+o;if(i<0||k<0||j<0||i>=W||k>=W||j>=H)continue;int id=(i*W+k)*H+j;if(!seen[id]&&v[id]==null){seen[id]=true;q.add(new int[]{c[0]+d[0],c[1]+d[1],c[2]+d[2]});}}}return new int[]{n,out};}
}
