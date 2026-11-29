package tv.vela.launcher;

import android.media.MediaPlayer;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.Util;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A track advertised in the current playback, with portable metadata for the next tune. */
final class VelaIptvTrack {
    final VelaPlaybackPanel.Group type;
    final Tracks.Group mediaGroup;
    final int index;
    final boolean selected;
    final String language,title,value;
    private final String labelKey,roleKey,idKey;

    private VelaIptvTrack(boolean audio,Tracks.Group mediaGroup,int index,boolean selected,
                          String language,String label,String role,String id){
        this.type=audio?VelaPlaybackPanel.Group.AUDIO:VelaPlaybackPanel.Group.SUBTITLES;
        this.mediaGroup=mediaGroup;
        this.index=index;
        this.selected=selected;
        this.language=normalize(language);
        String display=Locale.forLanguageTag(this.language).getDisplayName(Ui.locale());
        this.title=label!=null&&!label.trim().isEmpty()?label.trim():
                this.language.equals("und")||display.isEmpty()?L10n.text("Default"):display;
        labelKey=digest(label);
        roleKey=role;
        idKey=digest(id);
        value="iptv2|"+this.language+"|"+labelKey+"|"+roleKey+"|"+idKey;
    }
    private static String normalize(String code){
        if(code==null||code.length()>96||code.indexOf('|')>=0||code.trim().isEmpty())return "und";
        return Util.normalizeLanguageCode(code.trim());
    }
    private static String digest(String text){
        return text==null||text.trim().isEmpty()?"":LiveTvData.hash(text.trim()).substring(0,16);
    }
    static List<VelaIptvTrack> from(Tracks tracks){
        List<VelaIptvTrack> out=new ArrayList<>();
        for(Tracks.Group group:tracks.getGroups()){
            int type=group.getType();
            if(type!=C.TRACK_TYPE_AUDIO&&type!=C.TRACK_TYPE_TEXT)continue;
            for(int i=0;i<group.length;i++){
                if(!group.isTrackSupported(i))continue;
                Format f=group.getTrackFormat(i);
                String role=f.roleFlags+":"+(f.selectionFlags&C.SELECTION_FLAG_FORCED);
                out.add(new VelaIptvTrack(type==C.TRACK_TYPE_AUDIO,group,i,group.isTrackSelected(i),
                        f.language,f.label,role,f.id));
            }
        }
        return out;
    }
    static List<VelaIptvTrack> from(MediaPlayer player,MediaPlayer.TrackInfo[] tracks){
        List<VelaIptvTrack> out=new ArrayList<>();
        int audio=player.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO);
        int text=player.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT);
        for(int i=0;i<tracks.length;i++){
            MediaPlayer.TrackInfo info=tracks[i];
            int type=info.getTrackType();
            if(type!=MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO&&type!=MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT)continue;
            boolean sound=type==MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO;
            out.add(new VelaIptvTrack(sound,null,i,i==(sound?audio:text),info.getLanguage(),null,"",null));
        }
        return out;
    }
    static VelaIptvTrack best(List<VelaIptvTrack> tracks,VelaPlaybackPanel.Group type,String wanted){
        boolean legacy=wanted.startsWith("lang:");
        String[] parts=wanted.split("\\|",-1);
        if(!legacy&&(parts.length!=5||!parts[0].equals("iptv2")))return null;
        String raw=legacy?wanted.substring(5):parts[1];
        String language=normalize(raw);
        VelaIptvTrack best=null;
        int bestScore=0;
        for(VelaIptvTrack track:tracks){
            if(track.type!=type)continue;
            int score=0;
            if(track.language.equals(language))score=16;
            else if(track.language.startsWith(language+"-")||language.startsWith(track.language+"-"))score=1;
            else if(legacy&&raw.equalsIgnoreCase(Locale.forLanguageTag(track.language).getDisplayLanguage(Ui.locale())))score=16;
            else continue;
            // Label and role outrank a format ID that a new manifest may have reassigned.
            if(!legacy){
                if(!track.labelKey.isEmpty()&&track.labelKey.equals(parts[2]))score+=8;
                if(!track.roleKey.isEmpty()&&track.roleKey.equals(parts[3]))score+=4;
                if(!track.idKey.isEmpty()&&track.idKey.equals(parts[4]))score+=2;
            }
            if(score>bestScore||score==bestScore&&track.selected){best=track;bestScore=score;}
        }
        return best;
    }
    String field(){return type==VelaPlaybackPanel.Group.AUDIO?"audio":"sub";}
    String choiceId(List<VelaIptvTrack> tracks){
        for(VelaIptvTrack track:tracks)
            if(track!=this&&track.type==type&&track.value.equals(value))return "";
        return value;
    }
    String displayTitle(List<VelaIptvTrack> tracks){
        int count=0,number=0;
        for(VelaIptvTrack track:tracks){
            if(track.type!=type||!track.title.equals(title))continue;
            count++;
            if(track==this)number=count;
        }
        return count>1?title+" · "+number:title;
    }
}
