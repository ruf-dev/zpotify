import SwiftUI
import UIKit

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xff) / 255,
                  green: Double((hex >> 8) & 0xff) / 255,
                  blue: Double(hex & 0xff) / 255)
    }
}

enum ZpotifyColor {
    static let base = Color(hex: 0x0a0a0a)
    static let secondary = Color(hex: 0x141414)
    static let surface = Color(hex: 0x242424)
    static let card = Color(hex: 0x0d0d0d)
    static let player = Color(hex: 0x1a001a)
    static let primaryText = Color(hex: 0xf0f0f0)
    static let secondaryText = Color(hex: 0xa0a0a0)
    static let tertiaryText = Color(hex: 0x686868)
    static let disabled = Color(hex: 0x555555)
    static let accent = Color(hex: 0xd9007f)
    static let error = Color(hex: 0xc1253d)
    static let border = Color.white.opacity(0.06)
}

extension Font {
    static func zpotify(size: CGFloat, weight: Font.Weight = .regular) -> Font {
        // comfortaa.ttf is a variable font registering PostScript name Comfortaa-Regular;
        // SwiftUI .weight applies the font weight trait on its variable weight axis.
        return .custom("Comfortaa-Regular", size: size).weight(weight)
    }
}

struct ZpotifyLogo: View {
    var body: some View {
        GeometryReader { geometry in
            ZStack {
                Circle().fill(ZpotifyColor.accent)
                Path { path in
                    path.move(to: CGPoint(x: 0.26 * geometry.size.width, y: 0.32 * geometry.size.height))
                    path.addCurve(to: CGPoint(x: 0.74 * geometry.size.width, y: 0.29 * geometry.size.height), control1: CGPoint(x: 0.43 * geometry.size.width, y: 0.23 * geometry.size.height), control2: CGPoint(x: 0.61 * geometry.size.width, y: 0.25 * geometry.size.height))
                    path.addCurve(to: CGPoint(x: 0.27 * geometry.size.width, y: 0.71 * geometry.size.height), control1: CGPoint(x: 0.62 * geometry.size.width, y: 0.45 * geometry.size.height), control2: CGPoint(x: 0.38 * geometry.size.width, y: 0.54 * geometry.size.height))
                    path.addCurve(to: CGPoint(x: 0.75 * geometry.size.width, y: 0.68 * geometry.size.height), control1: CGPoint(x: 0.43 * geometry.size.width, y: 0.76 * geometry.size.height), control2: CGPoint(x: 0.61 * geometry.size.width, y: 0.75 * geometry.size.height))
                }
                .stroke(.black, style: StrokeStyle(lineWidth: geometry.size.width * 0.09, lineCap: .round, lineJoin: .round))
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityLabel("Zpotify")
    }
}
