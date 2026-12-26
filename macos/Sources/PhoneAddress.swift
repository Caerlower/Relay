import Foundation
enum PhoneAddress {
    static func resolve(_ input:String,mac:String)->String? {
        let value=input.trimmingCharacters(in:.whitespacesAndNewlines)
        let prefix=mac.split(separator:".").dropLast().joined(separator:".")
        let raw=value.contains(".") ? value : prefix+"."+value
        let parts=raw.split(separator:".",omittingEmptySubsequences:false)
        guard parts.count==4,parts.allSatisfy({(1...3).contains($0.count) && $0.allSatisfy({$0.isASCII && $0.isNumber})}) else{return nil}
        let nums=parts.compactMap{UInt8($0)}
        guard nums.count==4,nums[0]==10 || (nums[0]==172 && (16...31).contains(nums[1])) || (nums[0]==192 && nums[1]==168) else{return nil}
        let result=nums.map{String($0)}.joined(separator:".")
        return result==mac ? nil : result
    }
}
