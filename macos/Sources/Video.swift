import AVFoundation
import VideoToolbox

// Android emits Annex B. Collect slices for each picture and convert to AVCC.
final class Video {
    var bytes = [UInt8](), pos = 0, start = 0
    var sps = [UInt8](), pps = [UInt8](), picture = Data()
    var format: CMVideoFormatDescription?
    var lensReport:((String)->Void)?
    var count = 0
    let send: (CMSampleBuffer)->Void
    init(_ send: @escaping (CMSampleBuffer)->Void) { self.send = send }
    func feed(_ data: Data) {
        bytes.append(contentsOf: data)
        while pos+2 < bytes.count {
            if bytes[pos] == 0 && bytes[pos+1] == 0 && bytes[pos+2] == 1 {
                var end = pos
                while end > start && bytes[end-1] == 0 { end -= 1 }
                if end > start { nal(Array(bytes[start..<end])) }
                pos += 3
                start = pos
            } else { pos += 1 }
        }
        if start > 0 { bytes.removeFirst(start); pos -= start; start = 0 }
        if bytes.count > 16000000 { bytes.removeAll(); pos = 0 }
    }
    func finish() { feed(Data([0,0,1])); flush() }
    func nal(_ n: [UInt8]) {
        let kind = n[0] & 31
        if kind == 30 {
            if n.count<=160,let info=String(bytes:n.dropFirst(),encoding:.ascii),info.hasPrefix("RC1,"){lensReport?(info)}
            return
        }
        if kind == 7 || kind == 8 || kind == 9 { flush() }
        if kind == 7 { sps = n; format = nil }
        if kind == 8 { pps = n; format = nil }
        guard (kind == 1 || kind == 5), n.count > 1 else { return }
        if n[1] & 128 != 0 { flush() }
        if format == nil && !sps.isEmpty && !pps.isEmpty {
            sps.withUnsafeBufferPointer { a in pps.withUnsafeBufferPointer { b in
                _ = CMVideoFormatDescriptionCreateFromH264ParameterSets(allocator:nil,parameterSetCount:2,
                    parameterSetPointers:[a.baseAddress!,b.baseAddress!],parameterSetSizes:[a.count,b.count],
                    nalUnitHeaderLength:4,formatDescriptionOut:&format)
            }}
        }
        withUnsafeBytes(of: UInt32(n.count).bigEndian) { picture.append(contentsOf:$0) }
        picture.append(contentsOf:n)
    }
    func flush() {
        defer { picture = Data() }
        let size = picture.count
        guard size > 0, let format else { return }
        var block: CMBlockBuffer?, sample: CMSampleBuffer?
        guard CMBlockBufferCreateWithMemoryBlock(allocator:nil,memoryBlock:nil,blockLength:size,blockAllocator:nil,
            customBlockSource:nil,offsetToData:0,dataLength:size,flags:0,blockBufferOut:&block) == 0, let block else { return }
        guard picture.withUnsafeBytes({ CMBlockBufferReplaceDataBytes(with:$0.baseAddress!,blockBuffer:block,offsetIntoDestination:0,dataLength:size) }) == 0 else { return }
        var timing = CMSampleTimingInfo(duration:.invalid,presentationTimeStamp:CMClockGetTime(CMClockGetHostTimeClock()),decodeTimeStamp:.invalid)
        guard CMSampleBufferCreateReady(allocator:nil,dataBuffer:block,formatDescription:format,sampleCount:1,
            sampleTimingEntryCount:1,sampleTimingArray:&timing,sampleSizeEntryCount:1,sampleSizeArray:[size],sampleBufferOut:&sample) == 0,
            let sample else { return }
        let attachments = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary:true)! as NSArray
        (attachments[0] as! NSMutableDictionary)[kCMSampleAttachmentKey_DisplayImmediately] = true
        count += 1
        send(sample)
    }
}
