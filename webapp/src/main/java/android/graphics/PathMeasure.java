package android.graphics;

/** Distance sampling along the flattened first contour of each ink stroke. */
public final class PathMeasure {
    private final float[] points, distance;
    public PathMeasure(Path path, boolean closed) {
        float[] rings=path.rings();
        int n=rings[0]==0 ? 0 : (int)rings[1];
        distance=new float[n+(closed && n>1 ? 1:0)];
        points=new float[distance.length*2];
        if(n==0)return;
        System.arraycopy(rings,2,points,0,n*2);
        if(n<distance.length){points[2*n]=points[0];points[2*n+1]=points[1];}
        for(int i=1;i<distance.length;i++) {
            int p=i*2;
            distance[i]=distance[i-1]+(float)Math.hypot(points[p]-points[p-2],points[p+1]-points[p-1]);
        }
    }
    public float getLength(){return distance.length==0?0:distance[distance.length-1];}
    public boolean getPosTan(float d,float[] xy,float[] tangent) {
        if(getLength()==0)return false;
        d=Math.min(getLength(),Math.max(0,d));
        int i=1;
        while(i<distance.length-1 && (distance[i]<d || distance[i]==distance[i-1]))i++;
        float len=distance[i]-distance[i-1];
        for(int j=0;j<2;j++){
            int p=i*2+j;
            float v=(points[p]-points[p-2])/len;
            if(xy!=null)xy[j]=points[p-2]+v*(d-distance[i-1]);
            if(tangent!=null)tangent[j]=v;
        }
        return true;
    }
    public boolean getSegment(float start,float end,Path dest,boolean move) {
        start=Math.max(0,start);
        end=Math.min(end,getLength());
        if(start>=end)return false;
        float[] pos=new float[2];
        getPosTan(start,pos,null);
        if(move)dest.moveTo(pos[0],pos[1]);else dest.lineTo(pos[0],pos[1]);
        for(int i=1;i<distance.length && distance[i]<end;i++)
            if(distance[i]>start)dest.lineTo(points[2*i],points[2*i+1]);
        getPosTan(end,pos,null);
        dest.lineTo(pos[0],pos[1]);
        return true;
    }
}
