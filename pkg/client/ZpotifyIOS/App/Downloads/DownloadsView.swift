import SwiftUI
import ZpotifyCore

struct DownloadsView: View {
    @EnvironmentObject private var downloads: DownloadManager
    @EnvironmentObject private var player: AudioPlayerManager
    @Environment(\.dismiss) private var dismiss
    @State private var removing: DownloadedItem?
    @State private var removed = false
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Button { dismiss() } label: { Image(systemName: "chevron.left").frame(width: 44, height: 44) }
            Text("Downloads").font(.zpotify(size: 28, weight: .bold))
            Text("Available offline, even when you're logged out or without a connection.").foregroundStyle(ZpotifyColor.secondaryText)
            if downloads.items.isEmpty { Spacer(); Text("No downloaded songs yet. Download a track or playlist to listen to it offline.").frame(maxWidth: .infinity); Spacer() }
            else {
                ScrollView { LazyVStack { ForEach(Array(downloads.items.enumerated()), id: \.element.id) { index, item in
                    HStack {
                        Button { player.selectTrack(tracks: downloads.items.map(\.song), index: index, sourceId: "downloads", fallbackCoverPath: nil) } label: {
                            HStack { ArtworkView(coverURL: nil, localCoverURL: downloads.localCoverURL(for: item.id), seedKey: item.song.idKey).frame(width: 48, height: 48); VStack(alignment: .leading) { Text(item.song.title); Text(item.song.artists.map(\.name).joined(separator: ", ")).font(.caption).foregroundStyle(ZpotifyColor.secondaryText) }; Spacer() }
                        }.buttonStyle(.plain)
                        Button { removing = item } label: { Image(systemName: "trash").frame(width: 44, height: 44) }
                    }
                } } }
            }
        }.padding().frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading).background(ZpotifyColor.base).toolbar(.hidden, for: .navigationBar)
            .alert("Remove download", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), presenting: removing) { item in
                Button("Remove", role: .destructive) { downloads.remove(songId: item.id); removed = true; Task { try? await Task.sleep(nanoseconds: 2_000_000_000); removed = false } }
                Button("Cancel", role: .cancel) { removing = nil }
            } message: { item in Text("Remove \"\(item.song.title)\" from your offline downloads?") }
            .overlay(alignment: .top) { if removed { Text("Removed from downloads").padding().background(ZpotifyColor.surface, in: Capsule()) } }
    }
}
