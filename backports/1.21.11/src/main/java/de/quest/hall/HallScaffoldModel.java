package de.quest.hall;

import de.quest.network.HallPayload.ScaffoldKind;
import static de.quest.hall.HallScaffoldModel.Material.*;
import java.util.ArrayList;
import java.util.List;

/** Visual-only scenery and its preferred placement relative to the original plan. */
public final class HallScaffoldModel {
    public enum Material { TIMBER, PLANK, END_GRAIN, ROPE, STONE, STEEL, CLOTH }

    public record Part(double x,double y,double z,double dx,double dy,double dz,Material material,double tilt) {
        Part(double x,double y,double z,double dx,double dy,double dz,Material material) {
            this(x,y,z,dx,dy,dz,material,0);
        }
    }
    public record Placement(int x,int z,int height,int span,ScaffoldKind kind) {}

    private HallScaffoldModel() {}

    public static List<Placement> layout(HallPlan.Kind kind,int width,int height,int depth,int phase,int progress) {
        var standard = layout(width,height,depth,phase,progress);
        if (kind != HallPlan.Kind.GREAT_HALL) return standard;
        var result = new ArrayList<>(standard);
        int rearRun = Math.max(12, depth - 10);
        int leftRun = Math.max(4, depth / 3 - 4);
        int workHeight = switch (phase) {
            case 0 -> 3;
            case 1 -> Math.clamp(height / 3, 5, 8);
            case 2 -> Math.clamp(height / 2, 8, 13);
            default -> 4;
        };
        result.add(new Placement(-2, phase == 2 ? leftRun : rearRun, workHeight, 4, ScaffoldKind.TOWER));
        result.add(new Placement(width+1, phase == 2 ? leftRun-1 : rearRun + 1, workHeight-1, 4, ScaffoldKind.TOWER));
        return List.copyOf(result);
    }

    public static List<Placement> layout(int width,int height,int depth,int phase,int progress) {
        int side=width;
        int wallStart=Math.clamp(3+progress*2,2,Math.max(2,depth-11));
        int roofStart=Math.clamp(depth/2-2+progress*2,3,Math.max(3,depth-10));
        int wallHeight=Math.clamp(height/3,5,8);
        int roofHeight=Math.clamp(height*2/3,8,14);
        return switch (phase) {
            case 0 -> List.of(new Placement(-2,3,2,3,ScaffoldKind.STOCK),
                    new Placement(side,3,2,3,ScaffoldKind.STAKES),
                    new Placement(side,7,2,2,ScaffoldKind.BENCH));
            case 1 -> List.of(new Placement(-1,wallStart,wallHeight,7,ScaffoldKind.TOWER),
                    new Placement(side,wallStart+1,Math.max(4,wallHeight-2),5,ScaffoldKind.TOWER),
                    new Placement(-2,wallStart-2,2,2,ScaffoldKind.STOCK),
                    new Placement(side+1,wallStart-2,2,2,ScaffoldKind.BENCH));
            case 2 -> List.of(new Placement(-1,roofStart,roofHeight,8,ScaffoldKind.TOWER),
                    new Placement(side,Math.max(2,roofStart-3),Math.max(6,roofHeight-3),6,ScaffoldKind.TOWER),
                    new Placement(-2,roofStart-3,2,3,ScaffoldKind.STOCK),
                    new Placement(side+1,roofStart+5,2,2,ScaffoldKind.BENCH));
            default -> List.of(new Placement(-2,Math.max(3,depth/3),2,2,ScaffoldKind.BENCH),
                    new Placement(side,Math.max(3,depth/3),2,2,ScaffoldKind.STOCK));
        };
    }

    public static List<Part> parts(ScaffoldKind kind,int height,int span) {
        var parts=new ArrayList<Part>();
        switch (kind) {
            case STAKES -> {
                for (int z=0;z<span;z++) {
                    parts.add(new Part(.38,0,z+.09,.14,.94,.14,TIMBER));
                    parts.add(new Part(.36,.56,z+.08,.18,.12,.17,ROPE));
                    parts.add(new Part(.44,.60,z+.23,.033,.04,Math.min(.84,span-z-.23),ROPE));
                }
                parts.add(new Part(.38,0,span-.13,.14,.89,.13,TIMBER));
            }
            case STOCK -> {
                for (int z=0;z<span;z++) {
                    for (double x : new double[]{.15,.73}) parts.add(new Part(x,0,z+.06,.13,.10,.86,TIMBER));
                    if (span>1 && z==span-1) {
                        for (int i=0;i<4;i++) {
                            parts.add(new Part(.11,.10+i*.13,z+.11,.78,.118,.75,PLANK));
                            parts.add(new Part(.13,.13+i*.13,z+.089,.055,.04,.025,STEEL));
                            parts.add(new Part(.80,.13+i*.13,z+.089,.055,.04,.025,STEEL));
                        }
                        parts.add(new Part(.09,.62,z+.09,.82,.09,.79,PLANK));
                        parts.add(new Part(.15,.11,z+.07,.075,.63,.065,TIMBER));
                        parts.add(new Part(.76,.11,z+.07,.075,.63,.065,TIMBER));
                        parts.add(new Part(.39,.39,z+.055,.22,.105,.04,STEEL));
                        continue;
                    }
                    if (z%2==0) {
                        for (int row=0;row<3;row++) for (int j=0;j<4-row;j++)
                            parts.add(new Part(.10+.095*row+.20*j,.10+row*.16,z+.06+(j%2)*.035,.183,.148,.87-(j%3)*.045,
                                    row==0?TIMBER:PLANK));
                        for (double x : new double[]{.24,.67}) {
                            parts.add(new Part(x,.572,z+.10,.05,.03,.76,ROPE));
                            parts.add(new Part(x,.13,z+.075,.05,.46,.045,ROPE));
                        }
                    } else {
                        for (int row=0;row<2;row++) for (int j=0;j<3-row;j++)
                            parts.add(new Part(.12+j*.25+row*.13,.10+row*.23,z+.10+(j%2)*.055,.23,.215,.71-(j%2)*.09,STONE));
                        parts.add(new Part(.26,.54,z+.17,.57,.055,.46,CLOTH));
                        parts.add(new Part(.77,.34,z+.19,.05,.23,.43,CLOTH));
                    }
                }
            }
            case BENCH -> {
                for (double z : new double[]{.17,span-.29}) {
                    for (double x : new double[]{.15,.73}) {
                        parts.add(new Part(x,0,z,.12,.76,.12,TIMBER));
                        parts.add(new Part(x-.03,0,z-.024,.18,.065,.17,PLANK));
                    }
                    parts.add(new Part(.15,.24,z,.69,.09,.11,TIMBER));
                }
                for (int z=0;z<span;z++) {
                    parts.add(new Part(.16,.30,z+.05,.66,.074,.90,PLANK));
                    for (int slat=0;slat<4;slat++)
                        parts.add(new Part(.055+slat*.223,.68,z+.06,.206,.14,.88,TIMBER));
                }
                parts.add(new Part(.13,.824,.23,.63,.029,.39,CLOTH));
                parts.add(new Part(.29,.854,.29,.08,.082,.33,TIMBER));
                parts.add(new Part(.22,.891,.52,.22,.098,.105,STEEL));
                parts.add(new Part(.64,.829,.18,.11,.035,.36,STEEL));
                parts.add(new Part(.635,.838,.52,.12,.068,.15,TIMBER));
                if (span>1) {
                    parts.add(new Part(.31,.821,span-.81,.23,.14,.43,PLANK));
                    parts.add(new Part(.33,.96,span-.75,.19,.05,.28,STEEL));
                }
            }
            case TOWER -> {
                for (int bay=0;bay<span;bay+=2) posts(parts,bay+.08,height);
                posts(parts,span-.22,height);
                int firstDeck=height>=9?3:2;
                for (int deck=firstDeck;deck<height;deck+=3) {
                    for (int plank=0;plank<4;plank++)
                        parts.add(new Part(.06+plank*.224,deck,.04,.207,.125,span-.08,PLANK));
                    for (int bay=0;bay<span;bay+=2) {
                        double length=Math.min(1.85,span-bay-.25);
                        parts.add(new Part(.07,deck-.16,bay+.07,.87,.14,.13,TIMBER));
                        parts.add(new Part(.07,deck+.72,bay+.07,.87,.105,.11,TIMBER));
                        parts.add(new Part(.068,deck+.50,bay+.10,.095,.105,.17,ROPE));
                        if (length>.60) {
                            double rise=Math.min(1.95,deck);
                            double tilt=Math.atan2(rise,length);
                            double beam=Math.hypot(rise,length)-.07;
                            parts.add(new Part(.079,deck-rise+.042,bay+.14,.098,.092,beam,TIMBER,tilt));
                            parts.add(new Part(.166,deck-.055,bay+.14,.071,.081,beam,TIMBER,-tilt));
                        }
                    }
                    parts.add(new Part(.08,deck+.74,.075,.086,.10,span-.15,TIMBER));
                    parts.add(new Part(.08,deck+.41,.075,.038,.056,span-.15,ROPE));
                }
                for (double y=.24;y<height-.10;y+=.33)
                    parts.add(new Part(.24,y,.102,.43,.075,.083,PLANK));
                for (double x : new double[]{.21,.65})
                    parts.add(new Part(x,0,.095,.075,height,.089,TIMBER));
            }
        }
        return List.copyOf(parts);
    }

    private static void posts(List<Part> parts,double z,int height) {
        for (double x : new double[]{.075,.80}) {
            parts.add(new Part(x-.037,0,z-.025,.220,.095,.193,STONE));
            parts.add(new Part(x,.085,z,.14,height-.085,.14,TIMBER));
            parts.add(new Part(x-.014,.16,z-.013,.17,.104,.166,ROPE));
            for (int y=2;y<height;y+=3)
                parts.add(new Part(x-.015,y+.25,z-.013,.174,.141,.168,ROPE));
        }
    }
}
