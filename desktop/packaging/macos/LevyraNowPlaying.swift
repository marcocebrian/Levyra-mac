import AppKit
import CoreAudio
import Foundation
import MediaPlayer

public typealias CommandCallback = @convention(c) (UnsafePointer<CChar>?) -> Void

private var commandCallback: CommandCallback?
private var commandHandlers: [(MPRemoteCommand, Any)] = []
private var installedArtworkUrl = ""
private let artworkCache = NSCache<NSString, NSImage>()

@_cdecl("levyraWindowSetAppearance")
public func levyraWindowSetAppearance(_ window: UnsafeMutableRawPointer?, _ dark: Bool) {
    onMain {
        let nsWindow: NSWindow?
        if let window, UInt(bitPattern: window) != 0 {
            let object = unsafeBitCast(window, to: NSObject.self)
            nsWindow = object as? NSWindow ?? (object as? NSView)?.window
        } else {
            nsWindow = NSApp.windows.first { $0.isVisible && $0.styleMask.contains(.titled) }
        }
        guard let nsWindow else { return }
        nsWindow.appearance = NSAppearance(named: dark ? NSAppearance.Name.darkAqua : NSAppearance.Name.aqua)
        nsWindow.styleMask.insert(.fullSizeContentView)
        nsWindow.titleVisibility = .hidden
        nsWindow.titlebarAppearsTransparent = true
        nsWindow.backgroundColor = dark
            ? NSColor(srgbRed: 11.0 / 255.0, green: 11.0 / 255.0, blue: 12.0 / 255.0, alpha: 1.0)
            : NSColor(srgbRed: 243.0 / 255.0, green: 243.0 / 255.0, blue: 245.0 / 255.0, alpha: 1.0)
    }
}

@_cdecl("levyraNowPlayingStart")
public func levyraNowPlayingStart(_ callback: CommandCallback) {
    onMain {
        commandCallback = callback
        let center = MPRemoteCommandCenter.shared()
        bind(center.playCommand, "play")
        bind(center.pauseCommand, "pause")
        bind(center.togglePlayPauseCommand, "toggle")
        bind(center.nextTrackCommand, "next")
        bind(center.previousTrackCommand, "previous")
        bind(center.stopCommand, "stop")
        append(center.seekForwardCommand, center.seekForwardCommand.addTarget(handler: { event in
            let interval = (event as? MPSkipIntervalCommandEvent)?.interval ?? 5
            emit("seek:\(Int(interval))")
            return .success
        }))
        append(center.seekBackwardCommand, center.seekBackwardCommand.addTarget(handler: { event in
            let interval = (event as? MPSkipIntervalCommandEvent)?.interval ?? 5
            emit("seek:\(-Int(interval))")
            return .success
        }))
        append(center.changePlaybackPositionCommand, center.changePlaybackPositionCommand.addTarget(handler: { event in
            let position = (event as? MPChangePlaybackPositionCommandEvent)?.positionTime ?? 0
            emit("position:\(position)")
            return .success
        }))
    }
}

@_cdecl("levyraNowPlayingUpdate")
public func levyraNowPlayingUpdate(_ json: UnsafePointer<CChar>) {
    let text = String(cString: json)
    onMain {
        guard
            let data = text.data(using: .utf8),
            let values = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return }
        let trackId = values["trackId"] as? String ?? ""
        guard !trackId.isEmpty else {
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
            installedArtworkUrl = ""
            return
        }
        var info = [String: Any]()
        info[MPMediaItemPropertyTitle] = values["title"] as? String ?? "Levyra"
        info[MPMediaItemPropertyArtist] = values["artist"] as? String ?? ""
        info[MPMediaItemPropertyAlbumTitle] = values["album"] as? String ?? ""
        info[MPNowPlayingInfoPropertyExternalContentIdentifier] = trackId
        info[MPMediaItemPropertyPlaybackDuration] = values["duration"] as? Double ?? 0
        info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = values["position"] as? Double ?? 0
        info[MPNowPlayingInfoPropertyPlaybackRate] = values["rate"] as? Double ?? 0
        if let artworkUrl = values["artworkUrl"] as? String, !artworkUrl.isEmpty {
            if artworkUrl != installedArtworkUrl {
                installedArtworkUrl = artworkUrl
                info[MPMediaItemPropertyArtwork] = makeArtwork(artworkUrl)
            } else if let current = MPNowPlayingInfoCenter.default().nowPlayingInfo?[MPMediaItemPropertyArtwork] {
                info[MPMediaItemPropertyArtwork] = current
            }
        } else {
            installedArtworkUrl = ""
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}

@_cdecl("levyraNowPlayingStop")
public func levyraNowPlayingStop() {
    onMain {
        commandHandlers.forEach { command, target in command.removeTarget(target) }
        commandHandlers.removeAll()
        commandCallback = nil
        installedArtworkUrl = ""
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
}

private func onMain(_ work: @escaping () -> Void) {
    if Thread.isMainThread {
        work()
    } else {
        DispatchQueue.main.async(execute: work)
    }
}

private func bind(_ command: MPRemoteCommand, _ name: String) {
    command.isEnabled = true
    append(command, command.addTarget(handler: { _ in
        emit(name)
        return .success
    }))
}

private func append(_ command: MPRemoteCommand, _ handler: Any) {
    commandHandlers.append((command, handler))
}

private func emit(_ command: String) {
    command.withCString { pointer in
        commandCallback?(pointer)
    }
}

private func makeArtwork(_ raw: String) -> MPMediaItemArtwork? {
    guard let url = URL(string: raw) else { return nil }
    let key = raw as NSString
    if let cached = artworkCache.object(forKey: key) {
        return MPMediaItemArtwork(boundsSize: CGSize(width: 512, height: 512)) { _ in cached }
    }
    DispatchQueue.global(qos: .utility).async {
        var request = URLRequest(url: url)
        request.timeoutInterval = 3
        URLSession.shared.dataTask(with: request) { data, _, _ in
            guard let data, let image = NSImage(data: data) else { return }
            artworkCache.setObject(image, forKey: key)
        }.resume()
    }
    return MPMediaItemArtwork(boundsSize: CGSize(width: 512, height: 512)) { size in
        artworkCache.object(forKey: key) ?? NSImage(size: size)
    }
}

public typealias AudioDeviceCallback = @convention(c) (UnsafePointer<CChar>?) -> Void

@_cdecl("levyraMacAudioEnumerateDevices")
public func levyraMacAudioEnumerateDevices(_ callback: AudioDeviceCallback) {
    var devicesAddress = AudioObjectPropertyAddress(
        mSelector: kAudioHardwarePropertyDevices,
        mScope: kAudioObjectPropertyScopeGlobal,
        mElement: kAudioObjectPropertyElementMain
    )
    var dataSize: UInt32 = 0
    guard AudioObjectGetPropertyDataSize(
        AudioObjectID(kAudioObjectSystemObject), &devicesAddress, 0, nil, &dataSize
    ) == noErr else { return }
    let count = Int(dataSize) / MemoryLayout<AudioObjectID>.size
    guard count > 0 else { return }
    var devices = [AudioObjectID](repeating: 0, count: count)
    guard AudioObjectGetPropertyData(
        AudioObjectID(kAudioObjectSystemObject), &devicesAddress, 0, nil, &dataSize, &devices
    ) == noErr else { return }
    for device in devices {
        var streamsAddress = AudioObjectPropertyAddress(
            mSelector: kAudioDevicePropertyStreams,
            mScope: kAudioDevicePropertyScopeOutput,
            mElement: kAudioObjectPropertyElementMain
        )
        var streamsSize: UInt32 = 0
        guard AudioObjectGetPropertyDataSize(device, &streamsAddress, 0, nil, &streamsSize) == noErr,
              streamsSize > 0 else { continue }
        let uid = audioString(device, kAudioDevicePropertyDeviceUID)
        guard !uid.isEmpty else { continue }
        var ratesAddress = AudioObjectPropertyAddress(
            mSelector: kAudioDevicePropertyAvailableNominalSampleRates,
            mScope: kAudioObjectPropertyScopeGlobal,
            mElement: kAudioObjectPropertyElementMain
        )
        var ratesSize: UInt32 = 0
        var rates: [Int] = []
        if AudioObjectGetPropertyDataSize(device, &ratesAddress, 0, nil, &ratesSize) == noErr {
            let rangeCount = Int(ratesSize) / MemoryLayout<AudioValueRange>.size
            var ranges = [AudioValueRange](repeating: AudioValueRange(mMinimum: 0, mMaximum: 0), count: rangeCount)
            if AudioObjectGetPropertyData(device, &ratesAddress, 0, nil, &ratesSize, &ranges) == noErr {
                rates = ranges.flatMap { range -> [Int] in
                    let lower = Int(range.mMinimum.rounded())
                    let upper = Int(range.mMaximum.rounded())
                    guard lower > 0, upper >= lower else { return [] }
                    return ([lower, upper] + [22_050, 32_000, 44_100, 48_000, 64_000, 88_200, 96_000, 128_000, 176_400, 192_000, 256_000, 352_800, 384_000, 512_000, 768_000])
                        .filter { $0 >= lower && $0 <= upper }
                }
            }
        }
        var currentRate: Float64 = 0
        var currentAddress = AudioObjectPropertyAddress(
            mSelector: kAudioDevicePropertyNominalSampleRate,
            mScope: kAudioObjectPropertyScopeGlobal,
            mElement: kAudioObjectPropertyElementMain
        )
        var currentSize = UInt32(MemoryLayout<Float64>.size)
        if AudioObjectGetPropertyData(device, &currentAddress, 0, nil, &currentSize, &currentRate) != noErr {
            currentRate = 0
        }
        var format = AudioStreamBasicDescription()
        var formatAddress = AudioObjectPropertyAddress(
            mSelector: kAudioDevicePropertyStreamFormat,
            mScope: kAudioDevicePropertyScopeOutput,
            mElement: kAudioObjectPropertyElementMain
        )
        var formatSize = UInt32(MemoryLayout<AudioStreamBasicDescription>.size)
        if AudioObjectGetPropertyData(device, &formatAddress, 0, nil, &formatSize, &format) != noErr {
            format = AudioStreamBasicDescription()
        }
        var transport: UInt32 = 0
        var transportAddress = AudioObjectPropertyAddress(
            mSelector: kAudioDevicePropertyTransportType,
            mScope: kAudioObjectPropertyScopeGlobal,
            mElement: kAudioObjectPropertyElementMain
        )
        var transportSize = UInt32(MemoryLayout<UInt32>.size)
        if AudioObjectGetPropertyData(device, &transportAddress, 0, nil, &transportSize, &transport) != noErr {
            transport = 0
        }
        let payload: [String: Any] = [
            "uid": uid,
            "name": audioString(device, kAudioObjectPropertyName),
            "manufacturer": audioString(device, kAudioDevicePropertyDeviceManufacturer),
            "sampleRates": Array(Set(rates.filter { $0 > 0 })).sorted(),
            "currentSampleRate": Int(currentRate.rounded()),
            "bitDepth": Int(format.mBitsPerChannel),
            "floatFormat": (format.mFormatFlags & kAudioFormatFlagIsFloat) != 0,
            "builtInSpeaker": uid == "BuiltInSpeakerDevice",
            "airPlay": transport == kAudioDeviceTransportTypeAirPlay
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: payload),
              let json = String(data: data, encoding: .utf8) else { continue }
        json.withCString { callback($0) }
    }
}

@_cdecl("levyraMacAudioAcquireDevice")
public func levyraMacAudioAcquireDevice(_ uid: UnsafePointer<CChar>, _ sampleRate: Int32) -> Int32 {
    guard let device = audioDevice(uid) else { return kAudioHardwareUnknownPropertyError }
    var owner: pid_t = getpid()
    var hogAddress = AudioObjectPropertyAddress(
        mSelector: kAudioDevicePropertyHogMode,
        mScope: kAudioDevicePropertyScopeOutput,
        mElement: kAudioObjectPropertyElementMain
    )
    let hogSize = UInt32(MemoryLayout<pid_t>.size)
    let hogStatus = AudioObjectSetPropertyData(device, &hogAddress, 0, nil, hogSize, &owner)
    guard hogStatus == noErr else { return hogStatus }
    guard sampleRate > 0 else { return noErr }
    let rateStatus = setNominalSampleRate(device, Float64(sampleRate))
    if rateStatus != noErr {
        owner = 0
        _ = AudioObjectSetPropertyData(device, &hogAddress, 0, nil, hogSize, &owner)
    }
    return rateStatus
}

@_cdecl("levyraMacAudioSetDeviceSampleRate")
public func levyraMacAudioSetDeviceSampleRate(_ uid: UnsafePointer<CChar>, _ sampleRate: Int32) -> Int32 {
    guard sampleRate > 0, let device = audioDevice(uid) else { return kAudioHardwareUnknownPropertyError }
    return setNominalSampleRate(device, Float64(sampleRate))
}

@_cdecl("levyraMacAudioReleaseHog")
public func levyraMacAudioReleaseHog(_ uid: UnsafePointer<CChar>) -> Int32 {
    guard let device = audioDevice(uid) else { return kAudioHardwareUnknownPropertyError }
    var owner: pid_t = 0
    var hogAddress = AudioObjectPropertyAddress(
        mSelector: kAudioDevicePropertyHogMode,
        mScope: kAudioDevicePropertyScopeOutput,
        mElement: kAudioObjectPropertyElementMain
    )
    let hogSize = UInt32(MemoryLayout<pid_t>.size)
    return AudioObjectSetPropertyData(device, &hogAddress, 0, nil, hogSize, &owner)
}

@_cdecl("levyraMacAudioRestoreDeviceSampleRate")
public func levyraMacAudioRestoreDeviceSampleRate(_ uid: UnsafePointer<CChar>, _ sampleRate: Int32) -> Int32 {
    guard sampleRate > 0, let device = audioDevice(uid) else { return kAudioHardwareUnknownPropertyError }
    return setNominalSampleRate(device, Float64(sampleRate))
}

@_cdecl("levyraMacAudioReleaseDevice")
public func levyraMacAudioReleaseDevice(_ uid: UnsafePointer<CChar>, _ restoreSampleRate: Int32) -> Int32 {
    guard let device = audioDevice(uid) else { return kAudioHardwareUnknownPropertyError }
    var owner: pid_t = 0
    var hogAddress = AudioObjectPropertyAddress(
        mSelector: kAudioDevicePropertyHogMode,
        mScope: kAudioDevicePropertyScopeOutput,
        mElement: kAudioObjectPropertyElementMain
    )
    let hogSize = UInt32(MemoryLayout<pid_t>.size)
    let releaseStatus = AudioObjectSetPropertyData(device, &hogAddress, 0, nil, hogSize, &owner)
    guard releaseStatus == noErr, restoreSampleRate > 0 else { return releaseStatus }
    return setNominalSampleRate(device, Float64(restoreSampleRate))
}

private func audioDevice(_ uid: UnsafePointer<CChar>) -> AudioObjectID? {
    var devicesAddress = AudioObjectPropertyAddress(
        mSelector: kAudioHardwarePropertyDevices,
        mScope: kAudioObjectPropertyScopeGlobal,
        mElement: kAudioObjectPropertyElementMain
    )
    var dataSize: UInt32 = 0
    guard AudioObjectGetPropertyDataSize(
        AudioObjectID(kAudioObjectSystemObject), &devicesAddress, 0, nil, &dataSize
    ) == noErr else { return nil }
    let count = Int(dataSize) / MemoryLayout<AudioObjectID>.size
    var devices = [AudioObjectID](repeating: 0, count: count)
    guard AudioObjectGetPropertyData(
        AudioObjectID(kAudioObjectSystemObject), &devicesAddress, 0, nil, &dataSize, &devices
    ) == noErr else { return nil }
    let wanted = String(cString: uid)
    return devices.first { audioString($0, kAudioDevicePropertyDeviceUID) == wanted }
}

private func setNominalSampleRate(_ device: AudioObjectID, _ sampleRate: Float64) -> OSStatus {
    var address = AudioObjectPropertyAddress(
        mSelector: kAudioDevicePropertyNominalSampleRate,
        mScope: kAudioObjectPropertyScopeGlobal,
        mElement: kAudioObjectPropertyElementMain
    )
    var rate = sampleRate
    var size = UInt32(MemoryLayout<Float64>.size)
    let status = AudioObjectSetPropertyData(device, &address, 0, nil, size, &rate)
    guard status == noErr else { return status }
    for _ in 0..<50 {
        var current: Float64 = 0
        size = UInt32(MemoryLayout<Float64>.size)
        if AudioObjectGetPropertyData(device, &address, 0, nil, &size, &current) == noErr,
           abs(current - sampleRate) < 1 {
            return noErr
        }
        Thread.sleep(forTimeInterval: 0.01)
    }
    return kAudioHardwareUnsupportedOperationError
}

private func audioString(_ object: AudioObjectID, _ selector: AudioObjectPropertySelector) -> String {
    var address = AudioObjectPropertyAddress(
        mSelector: selector,
        mScope: kAudioObjectPropertyScopeGlobal,
        mElement: kAudioObjectPropertyElementMain
    )
    var size: UInt32 = 0
    guard AudioObjectGetPropertyDataSize(object, &address, 0, nil, &size) == noErr,
          size > 0 else { return "" }
    var storage = [UInt8](repeating: 0, count: Int(size))
    guard AudioObjectGetPropertyData(object, &address, 0, nil, &size, &storage) == noErr else { return "" }
    if size == MemoryLayout<CFString?>.size {
        let raw = storage.withUnsafeBytes { $0.loadUnaligned(as: UInt64.self) }
        guard let pointer = UnsafeRawPointer(bitPattern: Int(raw)) else { return "" }
        return Unmanaged<CFString>.fromOpaque(pointer).takeUnretainedValue() as String
    }
    storage.append(0)
    return storage.withUnsafeBufferPointer { buffer in
        guard let base = buffer.baseAddress else { return "" }
        return String(cString: base)
    }
}
