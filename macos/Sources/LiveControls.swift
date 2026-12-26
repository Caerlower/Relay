import SwiftUI

struct LensState:Equatable {
    let low,high,zoom,minEV,maxEV,exposure,step,caps,flags:Int
    let front,remote:Bool
    init?(_ raw:String){
        let parts=raw.split(separator:",",omittingEmptySubsequences:false)
        guard parts.count==13,parts.first=="RC1" else{return nil}
        let v=parts.dropFirst().compactMap{Int($0)}
        guard v.count==12,(1...100).contains(v[0]),(100...10000).contains(v[1]),
              (v[0]...v[1]).contains(v[2]),(-127...0).contains(v[3]),(0...127).contains(v[4]),
              (v[3]...v[4]).contains(v[5]),(0...10000).contains(v[6]),
              (0...31).contains(v[7]),(0...31).contains(v[8]),v[8] & ~v[7] == 0,
              v.suffix(3).allSatisfy({$0==0 || $0==1}) else{return nil}
        low=v[0];high=v[1];zoom=v[2];minEV=v[3];maxEV=v[4];exposure=v[5];step=v[6]
        caps=v[7];flags=v[8];front=v[9]==1;remote=v[10]==1
    }
}
struct LiveControls:View {
    @ObservedObject var session:Session
    let lens:LensState
    func toggle(_ label:String,_ icon:String,_ bit:Int,_ op:UInt8)->some View {
        let on=lens.flags & bit != 0
        return Button {session.send(op,on ? 0:1)} label:{
            Label(label,systemImage:icon).foregroundStyle(on ? Color.cyan : .white)
        }.help(label+(on ? " on":" off")).accessibilityValue(on ? "On":"Off")
    }
    var body:some View {
        VStack(spacing:12){
            if lens.remote {
                HStack(spacing:10){
                    Text(lens.front ? "Front":"Rear").font(.headline)
                    if lens.caps & 8 != 0 {
                        Button {session.send(70,0)} label:{Image(systemName:"camera.rotate.fill")}.help("Switch camera").accessibilityLabel("Switch camera")
                    }
                    Spacer()
                    ForEach([50,100,200,300,500].filter{(lens.low...lens.high).contains($0)},id:\.self){n in
                        Button(n==50 ? "0.5×":"\(n/100)×"){session.send(90,n)}
                            .foregroundStyle(lens.zoom==n ? Color.cyan:.white)
                    }
                    Spacer()
                    Button("Adjust",systemImage:"slider.horizontal.3"){session.details.toggle()}.help("Exposure, locks and stabilization")
                }
                if lens.high>lens.low {
                    HStack {
                        Image(systemName:"magnifyingglass")
                        Slider(value:Binding(get:{log(Double(session.localZoom ?? lens.zoom))},set:{session.adjust(90,Int(exp($0).rounded()))}),in:log(Double(lens.low))...log(Double(lens.high)),onEditingChanged:{editing in if !editing{session.finishAdjust(90)}})
                            .accessibilityLabel("Zoom")
                        Text(String(format:"%.2f×",Double(session.localZoom ?? lens.zoom)/100)).monospacedDigit().frame(width:65)
                    }
                }
                if session.details {
                Divider()
                if lens.maxEV>lens.minEV {
                    HStack {
                        Image(systemName:"sun.max.fill")
                        Slider(value:Binding(get:{Double(session.localEV ?? lens.exposure)},set:{session.adjust(69,Int($0.rounded()))}),in:Double(lens.minEV)...Double(lens.maxEV),step:1,onEditingChanged:{editing in if !editing{session.finishAdjust(69)}})
                            .disabled(lens.flags & 2 != 0).accessibilityLabel("Exposure compensation")
                        Text(String(format:"%+.1f EV",Double((session.localEV ?? lens.exposure)*lens.step)/1000)).monospacedDigit().frame(width:65)
                    }
                }
                HStack {
                    if lens.caps & 1 != 0 {toggle("Torch","flashlight.on.fill",1,84)}
                    if lens.caps & 2 != 0 {toggle("AE lock","sun.max",2,76)}
                    if lens.caps & 16 != 0 {toggle("AF lock","scope",16,65)}
                    if lens.caps & 4 != 0 {toggle("Stabilize","hand.raised",4,83)}
                    Button("Reset"){session.send(82,0)}
                }
                }
            } else {
                Label("Phone controls only · Allow Mac controls before starting the camera.",systemImage:"iphone").font(.callout)
            }
        }.buttonStyle(.glass).tint(.cyan).foregroundStyle(.white).frame(maxWidth:510)
        .padding(16).background(.black.opacity(0.51),in:.rect(cornerRadius:25)).glassEffect(.regular,in:.rect(cornerRadius:25)).environment(\.colorScheme,.dark)
    }
}
