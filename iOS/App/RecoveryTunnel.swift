import Foundation
@preconcurrency import NetworkExtension

/// The route from this phone back to itself. Never enumerate or modify another
/// provider's settings. No connect-on-demand.
///
/// iOS runs one VPN at a time, so starting ours replaces the owner's. When a
/// VPN they already run returns 10.7.0.1 to this phone, use it as it is.
@MainActor final class RecoveryTunnel {
    static let providerID=(Bundle.main.bundleIdentifier ?? "io.github.pallavag.skydive.live")+".route"
    private var session:NETunnelProviderSession?
    private(set) var shared=false
    /// Another VPN was up when ours started, so iOS has disconnected it.
    private(set) var displaced=false
    private static func idle(_ connection:NEVPNConnection)->Bool {
        connection.status == .disconnected || connection.status == .invalid
    }
    private static func settle(_ connection:NEVPNConnection,rounds:Int=45) async -> Bool {
        for _ in 0..<rounds {
            if idle(connection) {return true}
            try? await Task.sleep(for:.milliseconds(110))
        }
        return idle(connection)
    }
    enum Launch {case app, control(allowSwitch:Bool)}

    /// After the picker is approved, test whether an existing VPN can carry
    /// our connection while ScreenCaptureKit obtains its first samples. Never
    /// switch profiles until both samples are available.
    private var loopback: Task<Bool,Never>?
    func checkExistingRoute() {
        guard loopback == nil, LoopbackProbe.hasVPN() else {return}
        loopback=Task {await LoopbackProbe.returns()}
    }

    func start(service:UInt16=FlightPort.usual,launch:Launch = .app) async throws {
        // A previous stop may have completed while iOS had us suspended.
        // Never replace a live session or disturb a different provider.
        if let prior=session {
            guard await Self.settle(prior) else {throw FlightFault.vpnStop}
            session=nil
        }
        shared=false
        // This build has no VPN of its own, because a free Apple account can't
        // sign one. A loopback app, such as Clash Mi, has to be on.
        let first=loopback
        loopback=nil
        if let first,await first.value {shared=true;return}
        for _ in 0..<3 {
            try Task.checkCancellation()
            if await LoopbackProbe.returns() {shared=true;return}
            try? await Task.sleep(for:.milliseconds(300))
        }
        throw FlightFault.loopback
    }
    /// Apple's error domain and number, never its text.
    nonisolated private static func describe(_ error:Error)->String {
        let e=error as NSError
        return "\(e.domain) \(e.code)"
    }
    private static func reason(_ connection:NEVPNConnection) async -> String {
        await withCheckedContinuation { reply in
            connection.fetchLastDisconnectError { error in
                reply.resume(returning:error.map(describe) ?? "status \(connection.status.rawValue)")
            }
        }
    }
    func requestStop() { session?.stopVPNTunnel() }
    func close() async ->Bool {
        loopback?.cancel()
        loopback=nil
        guard let connection=session else {return true}
        connection.stopVPNTunnel()
        guard await Self.settle(connection) else {return false}
        if session === connection {session=nil}
        return true
    }
    func remove() async throws {}
}

#if DIVE_FLIGHT
extension RecoveryTunnel {
    var connected:Bool { shared || session?.status == .connected }
    /// An observation failure must never hold up cancelling or stopping the VPN.
    /// Every answer also renews the route, which ends by itself without its app.
    func progress() async -> Int {
        guard !shared else { return -4 }
        guard connected else { return -1 }
        guard let packet=await send([0x44,1]), packet.count==2, packet.first==1, let mask=packet.last else { return -2 }
        return Int(mask)
    }
    /// Point our own route at the port the pairing service is using.
    func follow(_ port:UInt16) async {
        guard !shared else { return }
        _=await send([0x44,2,UInt8(port>>8),UInt8(truncatingIfNeeded:port)])
    }
    /// Let the port search greet this phone's other high ports. The extension
    /// also ends this by itself after 45 seconds.
    func search(_ on:Bool) async {
        guard !shared else { return }
        _=await send([0x44,3,on ? 1:0])
    }
    private func send(_ bytes:[UInt8]) async -> Data? {
        guard let current=session, current.status == .connected else { return nil }
        return await withCheckedContinuation { completion in
            let reply=FlightRouteReply(completion)
            do {
                try current.sendProviderMessage(Data(bytes)) { packet in
                    Task { @MainActor in reply.finish(packet) }
                }
            } catch { reply.finish(nil); return }
            Task { @MainActor in
                try? await Task.sleep(for:.milliseconds(400))
                reply.finish(nil)
            }
        }
    }
}

@MainActor private final class FlightRouteReply {
    var completion:CheckedContinuation<Data?,Never>?
    init(_ completion:CheckedContinuation<Data?,Never>){self.completion=completion}
    func finish(_ packet:Data?) {
        guard let resume=completion else {return}
        completion=nil
        resume.resume(returning:packet)
    }
}
#endif
