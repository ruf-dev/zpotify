import SwiftUI
import UIKit

struct ArtworkView: View {
    let coverURL: URL?
    var localCoverURL: URL? = nil
    let seedKey: String
    var label: String? = nil

    private var palette: (Color, Color) {
        let palettes: [(UInt32, UInt32)] = [
            (0x280b25, 0x751144), (0x11182d, 0x403076), (0x10262b, 0x205d60),
            (0x2d1915, 0x7d4237), (0x1b1828, 0x60456d), (0x202514, 0x58613a),
            (0x261525, 0x863b5d)
        ]
        let index = seedKey.unicodeScalars.reduce(0) { ($0 + Int($1.value)) % palettes.count }
        return (Color(hex: palettes[index].0), Color(hex: palettes[index].1))
    }

    var body: some View {
        GeometryReader { geometry in
            ZStack {
                fallback
                if let localCoverURL, let image = UIImage(contentsOfFile: localCoverURL.path) {
                    Image(uiImage: image).resizable().scaledToFill()
                } else if let coverURL {
                    AsyncImage(url: coverURL) { phase in
                        if let image = phase.image {
                            image.resizable().scaledToFill()
                        }
                    }
                }
                if let label {
                    Text(label.uppercased()).font(.zpotify(size: 12, weight: .bold)).foregroundStyle(.white).padding(8)
                }
            }
            .frame(width: geometry.size.width, height: geometry.size.height)
            .clipped()
        }
        .aspectRatio(1, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }

    private var fallback: some View {
        GeometryReader { geometry in
            ZStack {
                LinearGradient(colors: [palette.0, palette.1], startPoint: .topLeading, endPoint: .bottomTrailing)
                Circle().fill(ZpotifyColor.accent.opacity(0.22))
                    .frame(width: geometry.size.width * 0.7)
                    .offset(x: geometry.size.width * 0.32, y: -geometry.size.height * 0.27)
                Circle().stroke(.white.opacity(0.12), lineWidth: geometry.size.width * 0.04)
                    .frame(width: geometry.size.width * 0.55)
                    .offset(x: -geometry.size.width * 0.22, y: geometry.size.height * 0.28)
            }
        }
    }
}
