import {writeFileSync} from "node:fs";
import {deflateSync, crc32} from "node:zlib";
import {fileURLToPath} from "node:url";
const base=fileURLToPath(new URL("../src/main/resources/assets/flytech/",import.meta.url));
const word=n=>{ const buf=Buffer.alloc(4);buf.writeUInt32BE(n);return buf; };
function chunk(id,data) {
    const body=Buffer.concat([Buffer.from(id),data]);
    return Buffer.concat([word(data.length),body,word(crc32(body))]);
}
export class Sprite {
    constructor(width=32,height=width) {
        this.w=width; this.h=height;
        this.data=Buffer.alloc(height*(4*width+1));
    }
    dot(x,y,c,a=255) {
        if (x<0||y<0||x>=this.w||y>=this.h) return;
        const i=y*(this.w*4+1)+1+x*4;
        this.data[i]=c>>16; this.data[i+1]=c>>8; this.data[i+2]=c; this.data[i+3]=a;
    }
    rect(x,y,r,b,c,a=255) {
        for(let i=x;i<=r;i++) for(let j=y;j<=b;j++) this.dot(i,j,c,a);
    }
    line(c,...pts) {
        for(let i=2;i<pts.length;i+=2) {
            let x=pts[i-2],y=pts[i-1],dx=pts[i]-x,dy=pts[i+1]-y;
            let n=Math.max(1,Math.abs(dx),Math.abs(dy));
            for(let j=0;j<=n;j++) this.dot(x+Math.round(dx*j/n),y+Math.round(dy*j/n),c);
        }
    }
    bevel(l,t,r,b,color=gun,hi=rim,low=coal) {
        this.rect(l,t,r,b,color);
        this.line(hi,l,b,l,t,r,t);
        this.line(low,l,b,r,b,r,t+1);
    }
    chamfer(l,t,r,b,k,c) {
        for(let y=t;y<=b;y++) {
            let inset=Math.max(0,k-Math.min(y-t,b-y));
            this.rect(l+inset,y,r-inset,y,c);
        }
    }
    save(path) {
        writeFileSync(base+"textures/"+path+".png",Buffer.concat([
            Buffer.from([137,80,78,71,13,10,26,10]),
            chunk("IHDR",Buffer.concat([word(this.w),word(this.h),Buffer.from([8,6,0,0,0])])),
            chunk("IDAT",deflateSync(this.data)),chunk("IEND",Buffer.alloc(0))]));
    }
}
