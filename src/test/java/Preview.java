import za.tiernation.pvp.ArenaShape;
import za.tiernation.pvp.ArenaShape.Theme;
import java.awt.*; import java.awt.image.BufferedImage; import java.io.File; import java.util.*;
import java.util.stream.IntStream;
/** Voxel preview of the arenas (flat colours, not Minecraft textures). */
public class Preview {
  static final Map<String,Integer> C=new HashMap<>();
  static void c(int rgb,String... n){for(String s:n)C.put(s,rgb);}
  static{c(0xd9cc96,"SANDSTONE","CUT_SANDSTONE");c(0xe3d8a8,"SMOOTH_SANDSTONE","CHISELED_SANDSTONE");c(0xb8611f,"RED_SANDSTONE","SMOOTH_RED_SANDSTONE");c(0xf4ce3c,"GOLD_BLOCK");c(0x8f3d2e,"RED_TERRACOTTA");c(0xa15325,"ORANGE_TERRACOTTA");c(0xece6df,"QUARTZ_PILLAR","QUARTZ_BRICKS","SMOOTH_QUARTZ");c(0xa12722,"RED_WOOL","RED_CONCRETE");c(0xf2fbfb,"SNOW_BLOCK");c(0xcfd5d6,"WHITE_CONCRETE");c(0x8db4fa,"PACKED_ICE");c(0x74a8fd,"BLUE_ICE");c(0x2489c7,"LIGHT_BLUE_CONCRETE");c(0x15778a,"CYAN_CONCRETE");c(0x9fd3e6,"LIGHT_BLUE_CONCRETE_POWDER");c(0x7d7d7d,"STONE","STONE_BRICKS","ANDESITE");c(0x866043,"DIRT");c(0x2a2329,"BLACKSTONE");c(0x35302f,"POLISHED_BLACKSTONE_BRICKS","POLISHED_BLACKSTONE");c(0x3c3539,"CRACKED_POLISHED_BLACKSTONE_BRICKS");c(0x37373a,"DEEPSLATE_TILES","POLISHED_DEEPSLATE");c(0x6b5230,"GILDED_BLACKSTONE");c(0x505056,"BASALT","POLISHED_BASALT");c(0xf5a35c,"SHROOMLIGHT");c(0x5a1fb0,"CRYING_OBSIDIAN");c(0xe8741c,"ORANGE_STAINED_GLASS","LAVA");c(0x6fa045,"GRASS_BLOCK");c(0x596e2d,"MOSS_BLOCK");c(0x6e775e,"MOSSY_COBBLESTONE","MOSSY_STONE_BRICKS");c(0x6d5533,"OAK_LOG");c(0x3f7a26,"OAK_LEAVES");c(0x7f7a55,"FLOWERING_AZALEA_LEAVES");c(0xdfe0dc,"CALCITE");c(0xb8d6cf,"SEA_LANTERN");c(0x335b4b,"DARK_PRISMARINE");c(0x63ab9e,"PRISMARINE_BRICKS");c(0xd8504a,"RED_STAINED_GLASS");c(0x4358c9,"BLUE_STAINED_GLASS");c(0xbfe3ea,"GLASS");c(0x8a8c88,"IRON_BARS");c(0xc0af79,"BIRCH_PLANKS","STRIPPED_BIRCH_WOOD");c(0x432b14,"DARK_OAK_PLANKS","DARK_OAK_LOG");}
  static final Set<String> missing=Collections.synchronizedSet(new TreeSet<>());
  public static void main(String[] a)throws Exception{
    int W=960,H=600;Theme[] th=Theme.values();BufferedImage sheet=new BufferedImage(W*2,H*3,1);Graphics2D g=sheet.createGraphics();g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    for(int i=0;i<6;i++){Theme t=th[i];boolean pod=i==5; if(pod)t=Theme.COLOSSEUM;
      BufferedImage im=pod?render(t,W,H,new double[]{-6,27,-17},new double[]{-24,33,0},62):render(t,W,H,new double[]{-20,64,-100},new double[]{0,6,-4},58);
      int x=(i%2)*W,y=(i/2)*H;g.drawImage(im,x,y,null);g.setColor(new Color(0,0,0,150));g.fillRect(x,y+H-46,W,46);g.setColor(Color.WHITE);g.setFont(new Font("DejaVu Sans",Font.BOLD,24));g.drawString(pod?"Drop room: the glass floor opens when the fight starts":t.title,x+18,y+H-15);}
    javax.imageio.ImageIO.write(sheet,"png",new File(a[0]));System.out.println("no colour: "+missing);}
  static BufferedImage render(Theme t,int W,int H,double[] eye,double[] at,double fov){
    int R=62,y0=ArenaShape.MIN_Y,ny=ArenaShape.MAX_Y-y0+1,n=2*R+1;int[] vox=new int[n*n*ny];
    IntStream.range(0,n).parallel().forEach(ix->{for(int iz=0;iz<n;iz++)for(int iy=0;iy<ny;iy++){String b=ArenaShape.block(t,ix-R,iy+y0,iz-R);if(b==null||b.equals("BARRIER"))continue;Integer c=C.get(b);if(c==null){missing.add(b);c=0xff00ff;}boolean glass=b.equals("GLASS")||b.equals("IRON_BARS")&&false;vox[(ix*n+iz)*ny+iy]=c|(glass?0x02000000:0x01000000);}});
    double[] f=norm(sub(at,eye)),r=norm(new double[]{-f[2],0,f[0]}),u={r[1]*f[2]-r[2]*f[1],r[2]*f[0]-r[0]*f[2],r[0]*f[1]-r[1]*f[0]};double k=Math.tan(Math.toRadians(fov/2));double[] sun=norm(new double[]{-.45,.8,-.35});
    BufferedImage im=new BufferedImage(W,H,1);IntStream.range(0,H).parallel().forEach(py->{for(int px=0;px<W;px++){double cr=0,cg=0,cb=0;for(int s=0;s<4;s++){double sx=((px+(s&1)*.5+.25)/W*2-1)*k,sy=(1-(py+(s>>1)*.5+.25)/H*2)*k*H/W;double[] d=norm(new double[]{f[0]+r[0]*sx+u[0]*sy,f[1]+r[1]*sx+u[1]*sy,f[2]+r[2]*sx+u[2]*sy});
      int c=trace(vox,n,ny,R,y0,eye,d,sun);cr+=c>>16&255;cg+=c>>8&255;cb+=c&255;}im.setRGB(px,py,(int)(cr/4)<<16|(int)(cg/4)<<8|(int)(cb/4));}});return im;}
  static int trace(int[] v,int n,int ny,int R,int y0,double[] o,double[] d,double[] sun){double[] h=new double[5];double tint=0;double[] p=o;int c=hit(v,n,ny,R,y0,o,d,h,400,true);if(h[4]>0)tint=Math.min(.35,h[4]*.12);
    int sky=mix(0xa9cdf0,0x5b93d6,Math.max(0,d[1]*1.6));int out;if(c==0)out=sky;else{int ax=(int)h[1];double lit=ax==1?(h[2]>0?1:.45):ax==0?.72:.84;double[] q={o[0]+d[0]*h[0]-d[0]*.001,o[1]+d[1]*h[0]-d[1]*.001,o[2]+d[2]*h[0]-d[2]*.001};q[ax]+=h[2]*.01;double[] hh=new double[5];if(hit(v,n,ny,R,y0,q,sun,hh,140,true)!=0)lit*=.62;
      double e=1;double[] w={q[0]-Math.floor(q[0]),q[1]-Math.floor(q[1]),q[2]-Math.floor(q[2])};for(int i=0;i<3;i++)if(i!=ax&&(w[i]<.05||w[i]>.95))e=.93;lit*=e;out=(int)Math.min(255,(c>>16&255)*lit)<<16|(int)Math.min(255,(c>>8&255)*lit)<<8|(int)Math.min(255,(c&255)*lit);out=mix(out,0xa9cdf0,Math.min(.3,h[0]/700));}
    return tint>0?mix(out,0xe6f6fa,tint):out;}
  static int hit(int[] v,int n,int ny,int R,int y0,double[] o,double[] d,double[] h,double max,boolean glass){int[] c={(int)Math.floor(o[0]),(int)Math.floor(o[1]),(int)Math.floor(o[2])},st=new int[3];double[] t=new double[3],dt=new double[3];for(int i=0;i<3;i++){st[i]=d[i]>0?1:-1;dt[i]=Math.abs(1/(Math.abs(d[i])<1e-9?1e-9:d[i]));t[i]=(d[i]>0?c[i]+1-o[i]:o[i]-c[i])*dt[i];}double T=0;int ax=1;while(T<max){int x=c[0]+R,y=c[1]-y0,z=c[2]+R;if(x>=0&&x<n&&z>=0&&z<n&&y>=0&&y<ny){int m=v[(x*n+z)*ny+y];if(m!=0&&T>0){if((m&0x02000000)!=0)h[4]++;else{h[0]=T;h[1]=ax;h[2]=-st[ax];return m&0xffffff|0x01000000;}}}ax=t[0]<t[1]?(t[0]<t[2]?0:2):(t[1]<t[2]?1:2);T=t[ax];t[ax]+=dt[ax];c[ax]+=st[ax];}return 0;}
  static int mix(int a,int b,double k){k=Math.min(1,k);int r=0;for(int s=0;s<24;s+=8)r|=(int)((a>>s&255)*(1-k)+(b>>s&255)*k)<<s;return r;}
  static double[] sub(double[] a,double[] b){return new double[]{a[0]-b[0],a[1]-b[1],a[2]-b[2]};}
  static double[] norm(double[] a){double l=Math.sqrt(a[0]*a[0]+a[1]*a[1]+a[2]*a[2]);return new double[]{a[0]/l,a[1]/l,a[2]/l};}
}
