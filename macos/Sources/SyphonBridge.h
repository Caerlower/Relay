#import <Foundation/Foundation.h>
#import <Metal/Metal.h>
// Public interface used from the Syphon framework provided with OBS.
NS_ASSUME_NONNULL_BEGIN
@interface SyphonMetalServer : NSObject
- (nullable instancetype)initWithName:(NSString *)name device:(id<MTLDevice>)device options:(nullable NSDictionary *)options;
- (void)publishFrameTexture:(id<MTLTexture>)texture onCommandBuffer:(id<MTLCommandBuffer>)buffer imageRegion:(NSRect)region flipped:(BOOL)flipped;
@property(readonly) BOOL hasClients;
- (void)stop;
@end
NS_ASSUME_NONNULL_END
