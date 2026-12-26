import SwiftUI
import AVFoundation
import CoreImage.CIFilterBuiltins
final class Screen: NSView {
    let video = AVSampleBufferDisplayLayer()
    override func makeBackingLayer() -> CALayer { video }
    override init(frame:NSRect) {
        super.init(frame:frame)
        wantsLayer = true
        video.videoGravity = .resizeAspect
    }
    required init?(coder:NSCoder) { fatalError() }
}
struct Player:NSViewRepresentable {
    let screen: Screen
    func makeNSView(context:Context)->Screen { screen }
    func updateNSView(_ view:Screen,context:Context) {}
}
func line(_ pipe:FileHandle)->String {
    var data=Data()
    while data.count<256 {
        let byte=pipe.readData(ofLength:1)
        if byte.isEmpty { return "" }
        if byte.first==10 { return String(decoding:data,as:UTF8.self) }
        data.append(byte)
    }
    return ""
}
final class Session:ObservableObject {
    @Published var lens:LensState?
    @Published var controlsVisible=true
    @Published var details=false
    @Published var localZoom:Int?
    @Published var localEV:Int?
    private var lastAdjust:TimeInterval=0
    func send(_ op:UInt8,_ value:Int){
        guard camera,live,lens?.remote==true,let command,let packet=UInt16(exactly:value) else{return}
        do {try command.fileHandleForWriting.write(contentsOf:Data([op,UInt8(packet>>8),UInt8(packet&255)]))}
        catch{stop("Camera controls disconnected. Reconnect the phone.")}
    }
    func adjust(_ op:UInt8,_ value:Int){
        if op==90 {localZoom=value}else{localEV=value}
        let now=ProcessInfo.processInfo.systemUptime
        if now-lastAdjust>=0.04 {
            send(op,op==90 ? value:value+128);lastAdjust=now
        }
    }
    func finishAdjust(_ op:UInt8){
        if op==90,let z=localZoom {send(90,z);localZoom=nil}
        if op==69,let e=localEV {send(69,e+128);localEV=nil}
    }
    @Published var showApps=false
    @Published var mode=0
    var wifiControl=false
    var videoSize=CGSize.zero
    func input(_ events:[(UInt8,Int)]){
        guard wifiControl,mode==0,!camera,live,let command else{return}
        var data=Data()
        for (op,value) in events{
            guard let v=UInt16(exactly:value) else{return}
            data.append(contentsOf:[op,UInt8(v>>8),UInt8(v&255)])
        }
        do{try command.fileHandleForWriting.write(contentsOf:data)}
        catch{stop("Control connection closed. Scan a fresh code.")}
    }
    @Published var camera=true
    @Published var uhd=false
    @Published var hd=true
    @Published var receiving=false
    var feed:CameraFeed?
    var lostFrames=0
    var profile:String {camera ? (uhd ? "cam2160":"cam1080") : (hd ? "1080":"720")}
    @Published var phone=""
    @Published var message=""
    @Published var qr:NSImage?
    @Published var endpoint=""
    @Published var running=false
    @Published var live=false
    @Published var resolution=""
    let screen=Screen(frame:.zero)
    var process:Process?
    var command:Pipe?
    @Published var connecting=false
    @Published var expires=Date()
    var target:String? { PhoneAddress.resolve(phone,mac:endpoint) }
    func begin(){
        guard let command,let target,!connecting else{return}
        connecting=true
        message="Connecting to your phone…"
        do {try command.fileHandleForWriting.write(contentsOf:Data((target+"\n").utf8))}
        catch {stop("Code expired. Start a new session.")}
    }
    func stop(_ text:String="") {
        videoSize = .zero
        lens=nil;localZoom=nil;localEV=nil;controlsVisible=true;details=false
        feed?.stop();feed=nil;receiving=false;lostFrames=0
        let old=process
        process=nil;command=nil;connecting=false
        if let old,old.isRunning { old.terminate() }
        qr=nil;running=false;live=false;message=text;resolution="";endpoint=""
        screen.video.sampleBufferRenderer.flush(removingDisplayedImage:true)
    }
    func start(){
        stop();phone=""
        let p=Process(), pipe=Pipe()
        p.executableURL=Bundle.main.executableURL!.deletingLastPathComponent().appendingPathComponent("RelayLink")
        p.arguments=[profile]+(wifiControl && mode==0 ? ["control4"]:[])
        command=Pipe();p.standardInput=command
        p.standardOutput=pipe;p.standardError=FileHandle.nullDevice
        do {try p.run()} catch {message="Couldn’t start the secure receiver.";return}
        running=true;process=p;message="Preparing session…"
        DispatchQueue.main.asyncAfter(deadline:.now()+120) { [weak self] in
            if let self,self.process===p,self.qr != nil {self.stop("This QR code expired. Get a new code and scan it again.")}
        }
        DispatchQueue.global(qos:.userInitiated).async { [self] in
            let input=pipe.fileHandleForReading
            let invite=line(input)
            let fields=invite.split(separator:"|")
            guard fields.count==6,fields.first=="relay3" else {
                DispatchQueue.main.async {if self.process===p {self.stop("Join a private Wi-Fi network on your Mac, then try again.")}}
                return
            }
            DispatchQueue.main.async {
                guard self.process===p else{return}
                let filter=CIFilter.qrCodeGenerator()
                let payload=invite+(self.mode==0 ? (self.wifiControl ? "|control4":"|usb"):"")
                filter.message=Data(payload.utf8);filter.correctionLevel="M"
                guard let output=filter.outputImage else {self.stop("QR code unavailable.");return}
                let large=output.transformed(by:CGAffineTransform(scaleX:6,y:6))
                guard let cg=CIContext().createCGImage(large,from:large.extent) else {self.stop();return}
                self.expires=Date().addingTimeInterval(120)
                self.qr=NSImage(cgImage:cg,size:.zero)
                self.endpoint=String(fields[1])
                self.message="Scan with Relay on your phone."
            }
            guard line(input)=="READY" else {
                DispatchQueue.main.async {if self.process===p {self.stop("Couldn’t reach your phone. Check the number and make sure you approved sharing. Both devices need the same private Wi-Fi.")}}
                return
            }
            DispatchQueue.main.async {if self.process===p {self.qr=nil;self.message="Connected · Waiting for video…"
                if self.camera {
                    self.feed=CameraFeed()
                    if self.feed==nil {self.stop("Couldn’t start the local Syphon camera output. Restart Relay.")}
                }}}
            let decoder=Video { sample in
                DispatchQueue.main.sync {
                    guard self.process===p else{return}
                    let renderer=self.screen.video.sampleBufferRenderer
                    if renderer.status == .failed {self.stop("Video stopped. Try a lower resolution.");return}
                    var output=sample
                    if self.camera {
                        guard let dim=sample.formatDescription?.dimensions,
                              dim.width==(self.uhd ? 3840 : 1920),dim.height==(self.uhd ? 2160 : 1080) else {
                            self.stop("Unexpected camera dimensions. Select 1080p and reconnect.");return
                        }
                        guard let feed=self.feed,let preview=feed.render(sample) else {
                            self.lostFrames+=1
                            if self.lostFrames>=30 {self.stop("Camera decoding failed. Try 1080p.")}
                            return
                        }
                        self.lostFrames=0
                        output=preview
                        if self.receiving != feed.clients { self.receiving=feed.clients }
                    }
                    if !self.live {
                        let d=sample.formatDescription!.dimensions
                        self.resolution="\(d.width) × \(d.height)"
                        self.videoSize=CGSize(width:Int(d.width),height:Int(d.height))
                        self.live=true
                    }
                    if !self.camera || renderer.isReadyForMoreMediaData {renderer.enqueue(output)}
                }
            }
            decoder.lensReport={raw in
                guard let state=LensState(raw) else{return}
                DispatchQueue.main.async {
                    if self.process===p && self.camera {
                        if self.lens?.front != state.front {self.localZoom=nil;self.localEV=nil}
                        self.lens=state
                    }
                }
            }
            while true {
                let data=input.availableData
                if data.isEmpty {break}
                decoder.feed(data)
            }
            DispatchQueue.main.async {if self.process===p {self.stop(self.live ? "Sharing stopped. Your phone is disconnected." : (self.camera ? "No camera frames received. Close other camera apps and try the rear lens at 1080p." : "No video received. Try 720p."))}}
        }
    }
}
struct Home:View {
    @StateObject var session=Session()
    @StateObject var remote=RemotePhone()

    @Environment(\.accessibilityReduceMotion) var reduced
    func step(_ number:String,_ title:String,_ detail:String)->some View {
        HStack(alignment:.top,spacing:12){
            Text(number).font(.system(size:13,weight:.bold,design:.rounded)).foregroundColor(Color.accentColor)
                .frame(width:25,height:25).background(.blue.opacity(0.11),in:Circle())
            VStack(alignment:.leading,spacing:4){
                Text(title).font(.system(size:16,weight:.semibold)).foregroundStyle(.primary)
                Text(detail).font(.system(size:14)).foregroundStyle(.secondary).lineSpacing(2).fixedSize(horizontal:false,vertical:true)
            }
        }
    }
    var appsGuide:some View {
        VStack(alignment:.leading,spacing:19){
            Label("Use your Pixel as a Mac webcam",systemImage:"video.fill").font(.title2.bold())
            step("1","Connect the Pixel","Select Camera in the sidebar. Keep Relay running while you use your camera.")
            step("2","Add the clean video in OBS","In Sources, click + → Syphon Client. Name it Pixel and choose Relay Camera. The preview should show only the lens.")
            step("3","Choose the virtual camera output","Open the gear beside Start Virtual Camera. Set Output Type to Source and choose Pixel. Then click Start Virtual Camera.")
            step("4","Allow the OBS camera extension if asked","Go to System Settings → General → Login Items & Extensions → Camera Extensions. Enable OBS and reopen OBS if prompted.")
            step("5","Choose OBS Virtual Camera","In Zoom, open Settings → Video & effects. In Photo Booth, open the Camera menu. Reopen the app if the camera is missing.")
            Text("Keep OBS open. No streaming or recording is needed. Your calling app may lower the resolution.").foregroundStyle(.secondary).fixedSize(horizontal:false,vertical:true)
            HStack{
                Button("Open OBS",systemImage:"arrow.up.forward.app"){
                    NSWorkspace.shared.open(URL(fileURLWithPath:"/Applications/OBS.app"))
                }.buttonStyle(.glass)
                Spacer()
                Button("Done"){session.showApps=false}.keyboardShortcut(.defaultAction).buttonStyle(.glassProminent)
            }
        }.frame(width:490).padding(30).background(Color(red:0.055,green:0.10,blue:0.18)).environment(\.colorScheme,.dark)
    }
    func nav(_ n:Int,_ name:String,_ icon:String)->some View {
        Button {
            guard session.mode != n else{return}
            session.wifiControl=false;remote.choose(0);session.stop();session.mode=n
            if n != 0 {session.camera=n==2;session.start()}
        } label:{
            HStack(spacing:11){
                Image(systemName:icon).frame(width:21).foregroundStyle(session.mode==n ? .white : Color.accentColor)
                Text(name).font(.system(size:14,weight:.medium))
                Spacer()
            }.padding(.horizontal,12).frame(height:40)
            .foregroundStyle(session.mode==n ? Color.white : .primary)
            .background(session.mode==n ? Color.accentColor : .clear,in:.rect(cornerRadius:11)).contentShape(Rectangle())
        }.buttonStyle(.plain).disabled(remote.active || remote.busy || session.connecting)
        .accessibilityAddTraits(session.mode==n ? .isSelected:[])
    }
    var sidebar:some View {
        VStack(alignment:.leading,spacing:5){
            HStack(spacing:9){
                Image(nsImage:NSImage(contentsOf:Bundle.main.resourceURL!.appendingPathComponent("Relay.icns")) ?? NSApp.applicationIconImage).resizable().frame(width:38,height:38)
                Text("Relay").font(.system(size:22,weight:.bold,design:.rounded))
            }.padding(.bottom,30).padding(.leading,6)
            nav(0,"Control","cursorarrow.click.2")
            nav(1,"Mirror","rectangle.on.rectangle")
            nav(2,"Camera","video")
            Spacer()
            Button {session.showApps=true} label:{Label("Webcam setup",systemImage:"questionmark.circle")}.buttonStyle(.plain).foregroundStyle(.secondary).padding(12)
        }.padding(.horizontal,14).padding(.top,52).padding(.bottom,18).frame(width:193)
        .background(.regularMaterial).background(Color.blue.opacity(0.06))
    }
    static let wallpaper=NSImage(contentsOf:Bundle.main.resourceURL!.appendingPathComponent("tide.jpg")) ?? NSImage(size:NSSize(width:1,height:1))
    var illustration:some View {
        ZStack {
            ForEach(0..<3){i in
                Circle().stroke(.blue.opacity(0.16-Double(i)*0.035),lineWidth:1).frame(width:155+CGFloat(i)*58)
            }
            ZStack {
                RoundedRectangle(cornerRadius:13).fill(.black).frame(width:159,height:101)
                Image(nsImage:Self.wallpaper).resizable().scaledToFill().frame(width:151,height:93).clipShape(.rect(cornerRadius:9))
                Capsule().fill(.linearGradient(colors:[.gray,.white,.gray],startPoint:.leading,endPoint:.trailing)).frame(width:183,height:6).offset(y:52)
            }.offset(x:-13,y:2).shadow(color:.blue.opacity(0.2),radius:12,y:8)
            ZStack {
                RoundedRectangle(cornerRadius:13).fill(.black).frame(width:53,height:106)
                Image(nsImage:Self.wallpaper).resizable().scaledToFill().frame(width:47,height:100).clipShape(.rect(cornerRadius:10))
                Circle().fill(.black).frame(width:5,height:5).offset(y:-44)
                Capsule().fill(.white).frame(width:17,height:2).offset(y:46)
            }.offset(x:67,y:12).shadow(color:.black.opacity(0.3),radius:6,y:5)
            Image(systemName:"cursorarrow").font(.system(size:29,weight:.bold)).foregroundStyle(.white).shadow(radius:3).offset(x:5,y:9)
        }.frame(maxWidth:.infinity).frame(height:164).background(.radialGradient(colors:[.blue.opacity(0.22),.blue.opacity(0.035)],center:.center,startRadius:5,endRadius:260)).clipShape(.rect(cornerRadius:22)).accessibilityHidden(true)
    }
    func route(_ n:Int,_ symbol:String,_ title:String,_ hint:String)->some View {
        Button {
            remote.choose(n)
            if n==4 || n==6 {
                session.wifiControl=n==6

                session.camera=false;session.start()
            }
        } label:{
            HStack(spacing:16){
                Image(systemName:symbol).font(.system(size:20,weight:.medium)).foregroundStyle(Color.accentColor).frame(width:42,height:42).background(.blue.opacity(0.1),in:.rect(cornerRadius:12))
                VStack(alignment:.leading,spacing:4){
                    Text(title).font(.system(size:16,weight:.semibold))
                    Text(hint).font(.system(size:13)).foregroundStyle(.secondary)
                }
                Spacer()
                Image(systemName:"chevron.right").foregroundStyle(.secondary)
            }.padding(.horizontal,17).frame(height:76).background(.background,in:.rect(cornerRadius:16))
            .overlay(RoundedRectangle(cornerRadius:16).stroke(.primary.opacity(0.09))).contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
    func heading(_ title:String,_ subtitle:String)->some View {
        VStack(alignment:.leading,spacing:6){
            Text(title).font(.system(size:29,weight:.bold)).tracking(-0.7)
            Text(subtitle).font(.system(size:15)).foregroundStyle(.secondary).fixedSize(horizontal:false,vertical:true)
        }
    }
    var controls:some View {
        VStack(alignment:.leading,spacing:18){
            if remote.route==0 {
                heading("Control your phone","Use your keyboard and mouse wirelessly. No Developer options needed.")
                illustration
                VStack(spacing:10){
                    route(6,"keyboard","Start wireless control","Click, swipe and type over encrypted Wi-Fi")
                    route(5,"gearshape","Other connections","USB-C or advanced debugging options")
                }
                Label("Android Accessibility · No Bluetooth or cloud account",systemImage:"lock.fill").foregroundStyle(.secondary)
            } else if remote.route==4 || remote.route==6 {
                Button("Connection options",systemImage:"chevron.left"){session.wifiControl=false;session.stop();remote.choose(0)}.buttonStyle(.link)
                pairing
            } else if remote.route==5 {
                Button("Connection options",systemImage:"chevron.left"){remote.choose(0)}.buttonStyle(.link)
                heading("Other connections","Alternative connections for advanced users.")
                route(4,"cable.connector","Start with USB-C","Screen over Wi-Fi · Input over USB")
                Text("Advanced · Android debugging grants broad access").font(.headline)
                route(1,"plus.circle.fill","Pair a new phone","First time using wireless debugging")
                route(2,"wifi","Reconnect over Wi-Fi","For a previously paired phone")
                route(3,"cable.connector","USB debugging","Use a cable for both video and input")
            } else if remote.active {
                heading("Phone window open","Use the Relay · Phone window to interact with Android.")
                illustration
                step("1","Click and drag","Click to tap, drag to swipe, or use two fingers on your trackpad to scroll.")
                step("2","Type and navigate","Click a text field to type. Right-click to go back.")
                Button("Stop control",role:.destructive){remote.stop()}.controlSize(.large)
            } else {
                Button("Connection options",systemImage:"chevron.left"){remote.choose(0)}.buttonStyle(.link).disabled(remote.busy)
                if remote.route==1 {
                    heading("Pair over Wi-Fi","Connect both devices to the same private Wi-Fi network.")
                    step("1","Open Settings on your Pixel","Go to System → Developer options → Wireless debugging. Turn it on.")
                    step("2","Tap “Pair device with pairing code”","Keep that dialog open. Copy its IP address and port together. The port changes each time.")
                    HStack(spacing:12){
                        VStack(alignment:.leading){Text("IP address and port").font(.headline);TextField("192.168.0.20:37123",text:$remote.address)}
                        VStack(alignment:.leading){Text("Pairing code").font(.headline);SecureField("6 digits",text:$remote.code)}.frame(width:137)
                    }.controlSize(.large).disabled(remote.busy)
                    if !remote.address.isEmpty && RemotePhone.pairingTarget(remote.address)==nil {Text("Include the port after the colon, for example 192.168.0.20:37123.").foregroundStyle(.orange)}
                } else {
                    heading(remote.wireless ? "Reconnect over Wi-Fi":"Connect with USB",remote.wireless ? "Keep your Pixel and Mac on the same private Wi-Fi.":"Connect your unlocked Pixel to this Mac with a USB data cable.")
                    step("1",remote.wireless ? "Turn on Wireless debugging":"Turn on USB debugging","On your Pixel, open Settings → System → Developer options.")
                    step("2",remote.wireless ? "Check paired devices":"Allow this Mac",remote.wireless ? "Look for this Mac under Wireless debugging. If it’s missing, go back and pair a new phone.":"Click Start control and approve this Mac on your Pixel if prompted. Retry after approval.")
                    Toggle("Turn off the phone display during control",isOn:$remote.dark).toggleStyle(.switch).disabled(remote.busy)
                    Text("Your Mac still shows the screen. If Android locks, you’ll need to unlock it.").foregroundStyle(.secondary)
                }
                Divider()
                Label("Debugging gives this Mac broad access until revoked. Only approve a trusted Mac. Turn debugging off when finished.",systemImage:"lock.shield").foregroundStyle(.secondary).fixedSize(horizontal:false,vertical:true)
                if !remote.note.isEmpty {Text(remote.note).font(.headline).fixedSize(horizontal:false,vertical:true)}
                HStack {
                    if remote.busy {ProgressView().controlSize(.small);Button("Cancel"){remote.stop()}}
                    Spacer()
                    Button(remote.route==1 ? "Pair phone":"Start control"){remote.begin(pair:remote.route==1)}.buttonStyle(.borderedProminent).controlSize(.large).keyboardShortcut(.defaultAction).disabled(remote.busy || (remote.route==1 && !remote.canPair))
                }
            }
        }
    }
    var pairing:some View {
        VStack(alignment:.leading,spacing:19){
            if session.wifiControl {
                heading("Wireless control","Join the same private Wi-Fi on both devices.")
                Label("Click to tap or type · Drag to swipe · Right-click to go back",systemImage:"keyboard").foregroundStyle(.secondary).fixedSize(horizontal:false,vertical:true)
            } else if session.mode==0 {
                heading("Connect with USB-C","Connect only your phone with a data cable. Keep both devices on the same Wi-Fi.")
            } else {
            heading(session.camera ? "Use your phone camera":"Mirror your screen",session.camera ? "Send clean video to OBS over local Wi-Fi.":"View your phone on this Mac. Choose Control for mouse and keyboard input.")
            }
            HStack {
                Label("Encrypted Wi-Fi",systemImage:"lock.fill").foregroundStyle(.secondary)
                Spacer()
                if session.camera {
                    Picker("Quality",selection:$session.uhd){Text("1080p").tag(false);Text("4K").tag(true)}.onChange(of:session.uhd){session.start()}
                } else {
                    Picker("Quality",selection:$session.hd){Text("720p").tag(false);Text("1080p").tag(true)}.onChange(of:session.hd){session.start()}
                }
            }.pickerStyle(.segmented).disabled(session.connecting)
            if session.connecting || (session.running && session.qr==nil){
                ProgressView(session.message).frame(maxWidth:.infinity).padding()
                Button("Cancel"){session.stop("Connection cancelled.")}
            } else if let qr=session.qr {
                HStack(spacing:23){
                    VStack{
                        Image(nsImage:qr).interpolation(.none).resizable().frame(width:198,height:198).padding(18).background(.white,in:.rect(cornerRadius:18)).privacySensitive().accessibilityLabel("One-time pairing code")
                        TimelineView(.periodic(from:.now,by:1)){ context in
                            let left=max(0,Int(session.expires.timeIntervalSince(context.date).rounded(.up)))
                            HStack {
                                Text(String(format:"%d:%02d left",left/60,left%60)).monospacedDigit()
                                Button("New code",systemImage:"arrow.clockwise"){session.start()}.buttonStyle(.link)
                            }.padding(.top,5)
                        }
                    }
                    VStack(alignment:.leading,spacing:22){
                        step("1","Scan with Relay","On the same Wi-Fi, open Relay on Android and tap Scan QR code.")
                        if session.wifiControl {
                            step("2","Connect and share","Enable Relay Control in Accessibility, return to Relay and approve control. Share the entire screen.")
                        } else if session.mode==0 {
                            step("2","Share your screen","Choose Entire screen on your phone. USB input controls the entire device.")
                        } else {step("2",session.camera ? "Start camera":"Approve sharing",session.camera ? "Choose a lens. Enable Mac controls if you want to adjust it here, then tap Start camera.":"Choose one app or your whole screen on Android.")}
                    }
                }
                Divider()
                step("3","Enter the number","Use the digits shown in Relay on your phone.")
                HStack {
                    TextField("Number or local IP address",text:$session.phone)
                    Button(session.mode==0 ? "Show screen":"Connect"){session.begin()}.keyboardShortcut(.defaultAction).buttonStyle(.borderedProminent).disabled(session.target==nil)
                }.controlSize(.large)
                if !session.phone.isEmpty && session.target==nil {Text("Check the number on your phone.").foregroundStyle(.orange)}
                if session.camera {Text("Local Syphon apps can access this video.").foregroundStyle(.secondary)}
            } else {
                Text(session.message).fixedSize(horizontal:false,vertical:true)
                Button("Get a new code"){session.start()}.buttonStyle(.borderedProminent).controlSize(.large)
            }
        }
    }
    var setup:some View {
        HStack(spacing:0){
            sidebar
            Divider()
            GeometryReader { geo in
                ScrollView {
                    Group {if session.mode==0 {controls} else {pairing}}
                        .frame(maxWidth:550,alignment:.leading).padding(.horizontal,34).padding(.vertical,36)
                        .frame(maxWidth:.infinity,minHeight:geo.size.height)
                }
            }.background(Color(nsColor:.windowBackgroundColor))
        }.ignoresSafeArea(.container,edges:.top)
    }
    var body:some View {
        ZStack {
            if session.live {
                Color.black.ignoresSafeArea()
                Player(screen:session.screen)
                if session.wifiControl {
                    PhoneSurface(session:session)
                } else if session.mode==0 {
                    VStack {
                        Spacer()
                        if remote.active {
                            Text("Left Option releases the mouse").font(.callout).padding(10).glassEffect()
                        } else {
                            VStack(spacing:9){
                                Text(remote.note.isEmpty ? "Check that the connected USB phone matches this screen." : remote.note)
                                    .multilineTextAlignment(.center).fixedSize(horizontal:false,vertical:true)
                                Button("Enable USB controls",systemImage:"keyboard"){remote.startUSBInput()}.buttonStyle(.borderedProminent)
                                Text("Click the USB window to type. Left Option releases the mouse.").font(.caption)
                            }.padding(16).frame(maxWidth:420).background(.black.opacity(0.84),in:.rect(cornerRadius:18)).foregroundStyle(.white)
                        }
                    }.padding(12)
                }
                if session.camera,let lens=session.lens,session.controlsVisible {
                    VStack {
                        if !session.receiving {Text("OBS → Sources → Syphon Client → Relay Camera").font(.callout).padding(9).glassEffect()}
                        Spacer()
                        LiveControls(session:session,lens:lens)
                    }.padding(18)
                } else if session.camera && !session.receiving {
                    VStack {
                        Spacer()
                        Label("OBS   →   Sources   →   +   →   Syphon Client   →   Relay Camera",systemImage:"video.fill")
                            .font(.callout.weight(.medium)).padding(14).glassEffect().padding(18)
                    }.allowsHitTesting(false)
                }
            } else {
                setup
            }
        }.frame(minWidth:session.live ? (session.camera ? 560:320):844,minHeight:session.live ? (session.camera ? 430:320):660)
        .toolbar {
            if session.live {
                if session.camera,session.lens != nil {
                    Button("Camera controls",systemImage:"slider.horizontal.3"){session.controlsVisible.toggle()}.help("Show or hide camera controls")
                }
                if session.camera {Label(session.receiving ? "Syphon connected" : "Relay Camera",systemImage:"video.fill")}
                if session.camera {Button("Use in video apps",systemImage:"questionmark.circle"){session.showApps=true}}
                if session.wifiControl {
                    Button("Back",systemImage:"chevron.left"){session.input([(78,1)])}
                    Button("Home",systemImage:"house"){session.input([(78,2)])}
                    Button("Recent apps",systemImage:"square.stack"){session.input([(78,3)])}
                }
                if session.mode==0 && remote.active {Button("Stop USB controls",systemImage:"keyboard.chevron.compact.down"){remote.stop()}}
                Text(session.resolution).monospacedDigit()
                Button("Full Screen",systemImage:"arrow.up.left.and.arrow.down.right"){NSApp.keyWindow?.toggleFullScreen(nil)}
                Button(session.camera ? "Stop Camera":"Stop Mirroring",systemImage:"stop.fill"){session.stop("Sharing stopped. Your phone is disconnected.")}.keyboardShortcut(".",modifiers:.command)
            }
        }

        .onChange(of:session.live){

            if !session.live {if remote.route==4 {remote.stop()}}
        }
        .sheet(isPresented:$session.showApps){appsGuide}
        .onAppear{
            if session.mode != 0 && !session.running {session.start()}
        }
        .onReceive(NotificationCenter.default.publisher(for:NSApplication.willTerminateNotification)){_ in remote.stop();session.stop()}
        .onDisappear{remote.stop();session.stop()}
    }
}
@main struct Relay:App {
    var body:some Scene {
        Window("Relay",id:"relay"){Home()}.windowStyle(.hiddenTitleBar).defaultSize(width:880,height:680)
    }
}
