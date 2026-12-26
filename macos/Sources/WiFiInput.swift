import SwiftUI

func phonePoint(_ point:CGPoint,_ bounds:CGRect,_ video:CGSize)->CGPoint? {
    guard video.width>0,video.height>0,bounds.width>0,bounds.height>0 else{return nil}
    let scale=min(bounds.width/video.width,bounds.height/video.height)
    let x=(point.x-bounds.midX)/(scale*video.width)+0.5
    let y=0.5-(point.y-bounds.midY)/(scale*video.height)
    guard (0...1).contains(x),(0...1).contains(y) else{return nil}
    return CGPoint(x:x*65535,y:y*65535)
}

final class PhoneView:NSView {
    weak var session:Session?
    var start:CGPoint?
    var down=0.0,lastScroll = -1.0
    override var acceptsFirstResponder:Bool {true}
    override func resignFirstResponder()->Bool {start=nil;return true}
    func position(_ e:NSEvent)->CGPoint?{
        guard let session,window?.isKeyWindow==true else{return nil}
        return phonePoint(convert(e.locationInWindow,from:nil),bounds,session.videoSize)
    }
    override func mouseDown(with e:NSEvent){
        window?.makeFirstResponder(self)
        start=position(e);down=e.timestamp
    }
    override func mouseUp(with e:NSEvent){
        defer{start=nil}
        guard let a=start,let b=position(e) else{return}
        gesture(a,b,max(45,min(1500,Int((e.timestamp-down)*1000))))
    }
    func gesture(_ a:CGPoint,_ b:CGPoint,_ duration:Int){
        session?.input([(88,Int(a.x)),(89,Int(a.y)),(85,Int(b.x)),(86,Int(b.y)),(71,duration)])
    }
    override func rightMouseDown(with e:NSEvent){if position(e) != nil {session?.input([(78,1)])}}
    override func scrollWheel(with e:NSEvent){
        guard let a=position(e),e.timestamp-lastScroll>0.14,e.scrollingDeltaY != 0 else{return}
        lastScroll=e.timestamp
        let d=e.scrollingDeltaY>0 ? 12500.0 : -12500.0
        gesture(a,CGPoint(x:a.x,y:max(0,min(65535,a.y+d))),110)
    }
    override func keyDown(with e:NSEvent){
        guard window?.isKeyWindow==true,!e.modifierFlags.contains(.command),!e.modifierFlags.contains(.control) else{return}
        if e.keyCode==53 {window?.makeFirstResponder(nil);return}
        let keys:[UInt16:Int]=[51:67,36:66,76:66,48:61,123:21,124:22,125:20,126:19]
        if let k=keys[e.keyCode]{session?.input([(75,k)]);return}
        for c in (e.characters ?? "").unicodeScalars where c.value<=65535 && !CharacterSet.controlCharacters.contains(c) && !(0xf700...0xf8ff).contains(c.value){
            session?.input([(84,Int(c.value))])
        }
    }
}
struct PhoneSurface:NSViewRepresentable {
    let session:Session
    func makeNSView(context:Context)->PhoneView {let v=PhoneView();v.session=session;return v}
    func updateNSView(_ v:PhoneView,context:Context){}
}
