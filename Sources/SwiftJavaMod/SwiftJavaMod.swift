// The Swift Programming Language
// https://docs.swift.org/swift-book

import MinecraftJavaAPI
import SwiftJava

public enum SwiftBridge {
    public static func attackSpeedDefault() -> Double {
        try! JavaClass<Attributes>().DEFAULT_ATTACK_SPEED
    }

    public static func hello() -> String {
        "Hello! from Swift"
    }

    public static func speedRule() -> PlayerEffectRule {
        PlayerEffectRule(
            amplifier: 50,
            durationTicks: 40,
            refreshThresholdTicks: 20
        )
    }

    public static func jumpBoostRule() -> PlayerEffectRule {
        PlayerEffectRule(
            amplifier: 10,
            durationTicks: 40,
            refreshThresholdTicks: 20
        )
    }
}

public struct PlayerEffectRule {
    public let amplifier: Int32
    public let durationTicks: Int32
    public let refreshThresholdTicks: Int32

    public init(
        amplifier: Int32,
        durationTicks: Int32,
        refreshThresholdTicks: Int32
    ) {
        self.amplifier = amplifier
        self.durationTicks = durationTicks
        self.refreshThresholdTicks = refreshThresholdTicks
    }

    public func shouldRefresh(
        currentAmplifier: Int32,
        currentDurationTicks: Int32
    ) -> Bool {
        currentAmplifier != amplifier
            || currentDurationTicks <= refreshThresholdTicks
    }
}
