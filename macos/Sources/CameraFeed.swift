import AVFoundation
import Metal
import VideoToolbox

// Decode once for both the native preview and the local Syphon surface.
// No capture of the window, toolbar, QR or phone screen occurs here.
final class CameraFeed {
    let device:MTLDevice
    let queue:MTLCommandQueue
    var cache:CVMetalTextureCache?
    let server:SyphonMetalServer
    var decoder:VTDecompressionSession?
    var active=true
    var clients:Bool { server.hasClients }
    init?(){
        guard let gpu=MTLCreateSystemDefaultDevice(), let q=gpu.makeCommandQueue(),
              let output=SyphonMetalServer(name:"Relay Camera",device:gpu,options:nil) else {return nil}
        device=gpu;queue=q;server=output
        guard CVMetalTextureCacheCreate(nil,nil,gpu,nil,&cache)==kCVReturnSuccess else {return nil}
    }
    func stop(){
        guard active else{return}
        active=false
        if let decoder { VTDecompressionSessionInvalidate(decoder) }
        decoder=nil
        server.stop()
    }
    deinit {stop()}
    func render(_ sample:CMSampleBuffer)->CMSampleBuffer? {
        guard active,let format=sample.formatDescription,let cache else{return nil}
        if decoder==nil {
            let attrs:[CFString:Any]=[kCVPixelBufferPixelFormatTypeKey:kCVPixelFormatType_32BGRA,
                kCVPixelBufferMetalCompatibilityKey:true,kCVPixelBufferIOSurfacePropertiesKey:[:]]
            guard VTDecompressionSessionCreate(allocator:nil,formatDescription:format,decoderSpecification:nil,
                imageBufferAttributes:attrs as CFDictionary,outputCallback:nil,decompressionSessionOut:&decoder)==noErr else{return nil}
            if let decoder {VTSessionSetProperty(decoder,key:kVTDecompressionPropertyKey_RealTime,value:kCFBooleanTrue)}
        }
        guard let decoder else{return nil}
        var decoded:CVPixelBuffer?
        let status=VTDecompressionSessionDecodeFrame(decoder,sampleBuffer:sample,flags:[],infoFlagsOut:nil){result,_,image,_,_ in
            if result==noErr {decoded=image}
        }
        guard status==noErr,let pixels=decoded else{return nil}
        let width=CVPixelBufferGetWidth(pixels),height=CVPixelBufferGetHeight(pixels)
        var wrapper:CVMetalTexture?
        guard CVMetalTextureCacheCreateTextureFromImage(nil,cache,pixels,nil,.bgra8Unorm,width,height,0,&wrapper)==0,
              let wrapper,let tex=CVMetalTextureGetTexture(wrapper),let commands=queue.makeCommandBuffer() else{return nil}
        server.publishFrameTexture(tex,on:commands,imageRegion:CGRect(x:0,y:0,width:width,height:height),flipped:false)
        commands.addCompletedHandler{_ in withExtendedLifetime((pixels,wrapper)){} }
        commands.commit()
        var desc:CMVideoFormatDescription?,preview:CMSampleBuffer?
        var timing=CMSampleTimingInfo(duration:.invalid,presentationTimeStamp:sample.presentationTimeStamp,decodeTimeStamp:.invalid)
        guard CMVideoFormatDescriptionCreateForImageBuffer(allocator:nil,imageBuffer:pixels,formatDescriptionOut:&desc)==0,
              let desc,CMSampleBufferCreateReadyWithImageBuffer(allocator:nil,imageBuffer:pixels,formatDescription:desc,sampleTiming:&timing,sampleBufferOut:&preview)==0,let preview else{return nil}
        let att=CMSampleBufferGetSampleAttachmentsArray(preview,createIfNecessary:true)! as NSArray
        (att[0] as! NSMutableDictionary)[kCMSampleAttachmentKey_DisplayImmediately]=true
        return preview
    }
}
