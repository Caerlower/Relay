import SwiftUI
final class RemotePhone: ObservableObject {
    @Published var route=0
    @Published var wireless=true
    func choose(_ n:Int){
        stop();address="";route=n;wireless=n != 3
    }
    @Published var address=""
    @Published var code=""
    @Published var dark=false
    @Published var busy=false
    @Published var active=false
    @Published var note=""
    private var task:Process?
    private var server:Process?
    private var socket=""
    static func pairingTarget(_ input:String)->String? {
        let parts=input.split(separator:":",omittingEmptySubsequences:false)
        guard parts.count==2,parts[0].contains("."),
              let ip=PhoneAddress.resolve(String(parts[0]),mac:""),
              let port=UInt16(parts[1]),port>=1024 else{return nil}
        return "\(ip):\(port)"
    }
    var canPair:Bool {Self.pairingTarget(address) != nil && code.count==6 && code.allSatisfy{$0.isASCII && $0.isNumber}}
    static func device(_ output:String,wireless:Bool)->String? {
        let ids=output.split(separator:"\n").compactMap { row -> String? in
            let f=row.split(whereSeparator:{$0.isWhitespace})
            guard f.count>1,f[1]=="device" else{return nil}
            let id=String(f[0])
            if wireless {return id.hasSuffix("._adb-tls-connect._tcp") || id.hasSuffix("._adb-tls-connect._tcp.") ? id:nil}
            return f.contains(where:{$0.hasPrefix("usb:")}) && !id.contains(":") ? id:nil
        }
        return ids.count==1 ? ids.first:nil
    }
    func stop(){
        let old=task;task=nil
        if old?.isRunning==true {old?.terminate()}
        if server?.isRunning==true {server?.terminate()}
        server=nil;busy=false;active=false;code="";note=""
    }
    private func process(_ name:String,_ args:[String])->Process {
        let p=Process(),dir=Bundle.main.resourceURL!.appendingPathComponent("Control")
        p.executableURL=dir.appendingPathComponent(name);p.arguments=args
        p.environment=["HOME":NSHomeDirectory(),"PATH":"/usr/bin:/bin","ADB_SERVER_SOCKET":socket,
            "ADB":dir.appendingPathComponent("adb").path,"SCRCPY_SERVER_PATH":dir.appendingPathComponent("scrcpy-server").path,
            "ADB_MDNS":wireless ? "1":"0","ADB_MDNS_AUTO_CONNECT":"adb-tls-connect"]
        p.standardOutput=FileHandle.nullDevice;p.standardError=FileHandle.nullDevice;p.standardInput=FileHandle.nullDevice
        return p
    }
    func startUSBInput(){
        guard route==4,task==nil,server==nil,!busy,!active else{return}
        let p=process("scrcpy",["--otg","--window-title=Relay USB · Left Option releases mouse"])
        task=p
        p.terminationHandler={ [weak self] finished in
            DispatchQueue.main.async {
                guard let self,self.task===finished else{return}
                self.stop()
                self.note=finished.terminationStatus==0 ? "USB controls closed." : "USB unavailable. Unlock your phone and connect just one Android device with a data cable."
            }
        }
        do {try p.run();active=true;note=""}
        catch {stop();note="Couldn’t open USB controls."}
    }
    func begin(pair:Bool){
        guard !busy,!active else{return}
        let destination=Self.pairingTarget(address)
        if pair && (!wireless || !canPair) {return}
        let secret=pair ? code:"";code="";busy=true
        note=pair ? "Pairing with your phone…":"Looking for one authorized phone…"
        if server?.isRunning != true {
            socket="tcp:127.0.0.1:\(Int.random(in:49152...65535))"
            let daemon=process("adb",["-L",socket.replacingOccurrences(of:"127.0.0.1:",with:""),"server","nodaemon"])
            do {try daemon.run();server=daemon} catch {stop();note="Couldn’t start Android Debug Bridge.";return}
        }
        guard let daemon=server else{return}
        DispatchQueue.main.asyncAfter(deadline:.now()+2.5){[weak self] in
            guard let self,self.server===daemon else{return}
            guard daemon.isRunning else{self.stop();self.note="Debug bridge unavailable. Retry.";return}
            let args=pair ? ["pair",destination!] : ["devices","-l"]
            let client=self.process("adb",args),out=Pipe(),input=Pipe()
            client.standardOutput=out;client.standardInput=input
            self.task=client
            do {try client.run()} catch {self.stop();self.note="Couldn’t open the debug bridge.";return}
            if pair {try? input.fileHandleForWriting.write(contentsOf:Data((secret+"\n").utf8))}
            try? input.fileHandleForWriting.close()
            DispatchQueue.main.asyncAfter(deadline:.now()+20){[weak self] in
                if self?.task===client,client.isRunning {client.terminate()}
            }
            DispatchQueue.global().async {
                let result=String(decoding:out.fileHandleForReading.readDataToEndOfFile(),as:UTF8.self)
                client.waitUntilExit()
                DispatchQueue.main.async {
                    guard self.task===client else{return}
                    self.task=nil;self.busy=false
                    if pair {
                        if result.contains("Successfully paired") {self.address="";self.route=2;self.note="Paired. Close the code on your Pixel, then click Start control."}
                        else {self.stop();self.note="Pairing failed. Use the current pairing port and six digits."}
                    } else if let id=Self.device(result,wireless:self.wireless) {
                        self.launch(id)
                    } else {
                        self.note=self.wireless ? "Need one paired phone. Check Wireless debugging and Wi-Fi, wait a few seconds and retry." : "Connect one phone, approve USB debugging and retry."
                    }
                }
            }
        }
    }
    private func launch(_ id:String){
        var args=["--serial",id,"--window-title=Relay · Phone","--keyboard=uhid","--no-audio","--no-clipboard-autosync","--no-power-on","--force-adb-forward"]
        if dark {args.append("--turn-screen-off")}
        let p=process("scrcpy",args);task=p
        p.terminationHandler={ [weak self] finished in
            DispatchQueue.main.async {
                guard let self,self.task===finished else{return}
                self.stop();self.note=finished.terminationStatus==0 ? "Control ended." : "Connection ended. Check debugging and unlock the phone, then retry."
            }
        }
        do {try p.run();active=true;note="Click to tap, drag to swipe, scroll or type in the phone window."}
        catch {stop();note="Couldn’t launch scrcpy."}
    }
}
