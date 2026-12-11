import WidgetKit
import SwiftUI
import UIKit

// MARK: - Data shared by the app

/// One show the app wrote to the shared folder (see WidgetSync.kt).
struct WidgetShow: Decodable, Identifiable {
    let key: String
    let animeId: Int?
    let title: String
    let subtitle: String?
    let coverUrl: String?
    let coverColor: String?
    let fraction: Double
    let leftMs: Int64
    var id: String { key }
}

struct WidgetSnapshot: Decodable {
    let updatedAt: Int64
    let shows: [WidgetShow]
}

enum Shared {
    static func load() -> [WidgetShow] {
        guard let data = WidgetStore.load(), let snap = try? JSONDecoder().decode(WidgetSnapshot.self, from: data) else { return [] }
        return snap.shows
    }
}

// MARK: - Timeline

struct ShowEntry: Identifiable {
    let show: WidgetShow
    let cover: UIImage?
    var id: String { show.key }
}

struct ContinueEntry: TimelineEntry {
    let date: Date
    let shows: [ShowEntry]
}

struct ContinueProvider: TimelineProvider {
    func placeholder(in context: Context) -> ContinueEntry {
        ContinueEntry(date: .now, shows: [ShowEntry(show: WidgetShow(key: "p", animeId: nil, title: "Frieren", subtitle: "Episode 12", coverUrl: nil, coverColor: "#5B4BD9", fraction: 0.4, leftMs: 840_000), cover: nil)])
    }

    func getSnapshot(in context: Context, completion: @escaping (ContinueEntry) -> Void) {
        completion(entry(limit: context.family == .systemSmall ? 1 : 4))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<ContinueEntry>) -> Void) {
        // The app asks for a reload whenever progress changes; the hourly refresh only catches a missed one.
        completion(Timeline(entries: [entry(limit: context.family == .systemSmall ? 1 : 4)], policy: .after(.now.addingTimeInterval(3600))))
    }

    private func entry(limit: Int) -> ContinueEntry {
        let shows = Shared.load().prefix(limit).map { ShowEntry(show: $0, cover: cover($0.coverUrl)) }
        return ContinueEntry(date: .now, shows: Array(shows))
    }

    /// Widgets can't load images while drawing, so covers are fetched here, small, with a cache in the shared folder.
    private func cover(_ url: String?) -> UIImage? {
        guard let url, let remote = URL(string: url) else { return nil }
        let name = String(url.hashValue, radix: 16) + ".jpg"
        let cache = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("covers", isDirectory: true)
        if let cache, let data = try? Data(contentsOf: cache.appendingPathComponent(name)), let img = UIImage(data: data) { return img }
        guard let data = try? Data(contentsOf: remote), let img = UIImage(data: data) else { return nil }
        let small = img.preparingThumbnail(of: CGSize(width: 240, height: 240 * img.size.height / max(img.size.width, 1))) ?? img
        if let cache {
            try? FileManager.default.createDirectory(at: cache, withIntermediateDirectories: true)
            try? small.jpegData(compressionQuality: 0.8)?.write(to: cache.appendingPathComponent(name))
        }
        return small
    }
}

// MARK: - Look

private extension Color {
    static let accent = Color(light: 0x5B4BD9, dark: 0xA89DFF)
    static let canvas = Color(light: 0xF6F5FA, dark: 0x111018)
    static let ink = Color(light: 0x1C1B26, dark: 0xEEEBF7)
    static let inkSoft = Color(light: 0x6E6B80, dark: 0x9E9AB2)

    init(light: UInt32, dark: UInt32) {
        self.init(UIColor { $0.userInterfaceStyle == .dark ? UIColor(hex: dark) : UIColor(hex: light) })
    }

    init?(hexString: String?) {
        guard var s = hexString?.trimmingCharacters(in: .whitespaces), !s.isEmpty else { return nil }
        if s.hasPrefix("#") { s.removeFirst() }
        guard s.count == 6, let v = UInt32(s, radix: 16) else { return nil }
        self.init(UIColor(hex: v))
    }
}

private extension UIColor {
    convenience init(hex: UInt32) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
    }
}

private func left(_ ms: Int64) -> String {
    let m = Int(ms / 60_000)
    return m >= 60 ? "\(m / 60)h \(m % 60)m left" : "\(max(m, 1))m left"
}

private func link(_ s: WidgetShow) -> URL { URL(string: "yume://resume/\(s.key.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s.key)")! }

struct Bar: View {
    let fraction: Double
    var tint: Color = .accent
    var track: Color = Color.inkSoft.opacity(0.2)
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(track)
                Capsule().fill(tint).frame(width: max(4, g.size.width * fraction))
            }
        }
        .frame(height: 4)
    }
}

struct Cover: View {
    let entry: ShowEntry
    var body: some View {
        ZStack {
            (Color(hexString: entry.show.coverColor) ?? .accent).opacity(0.5)
            if let img = entry.cover { Image(uiImage: img).resizable().scaledToFill() }
        }
        .clipped()
    }
}

struct EmptyCard: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Image(systemName: "play.circle.fill").font(.system(size: 26)).foregroundStyle(Color.accent)
            Spacer()
            Text("Nothing in progress").font(.system(size: 14, weight: .semibold)).foregroundStyle(Color.ink)
            Text("Start an episode in Yume and it shows up here.").font(.system(size: 11, weight: .medium)).foregroundStyle(Color.inkSoft)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .padding(14)
    }
}

/// Small: the last show, full bleed, with its progress along the bottom.
struct SmallView: View {
    let entry: ShowEntry
    var body: some View {
        ZStack(alignment: .bottomLeading) {
            LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .center, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 3) {
                Text(entry.show.title).font(.system(size: 14, weight: .bold)).foregroundStyle(.white).lineLimit(2)
                Text(left(entry.show.leftMs)).font(.system(size: 11, weight: .medium)).foregroundStyle(.white.opacity(0.75))
                Bar(fraction: entry.show.fraction, tint: .white, track: .white.opacity(0.25)).padding(.top, 4)
            }
            .padding(14)
        }
        .widgetURL(link(entry.show))
    }
}

struct Row: View {
    let entry: ShowEntry
    var body: some View {
        Link(destination: link(entry.show)) {
            HStack(spacing: 10) {
                Cover(entry: entry).frame(width: 34, height: 48).clipShape(RoundedRectangle(cornerRadius: 7, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    Text(entry.show.title).font(.system(size: 13, weight: .semibold)).foregroundStyle(Color.ink).lineLimit(1)
                    Text([entry.show.subtitle, left(entry.show.leftMs)].compactMap { $0 }.joined(separator: " · "))
                        .font(.system(size: 11, weight: .medium)).foregroundStyle(Color.inkSoft).lineLimit(1)
                    Bar(fraction: entry.show.fraction).padding(.top, 3)
                }
                Image(systemName: "play.fill").font(.system(size: 12, weight: .bold)).foregroundStyle(Color.accent)
                    .frame(width: 28, height: 28).background(Color.accent.opacity(0.14), in: Circle())
            }
        }
    }
}

struct ListView: View {
    let entries: [ShowEntry]
    let max: Int
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Continue watching").font(.system(size: 13, weight: .bold)).foregroundStyle(Color.ink)
                Spacer()
                Text("Yume").font(.system(size: 11, weight: .heavy)).foregroundStyle(Color.accent)
            }
            ForEach(entries.prefix(max)) { Row(entry: $0) }
            Spacer(minLength: 0)
        }
        .padding(14)
    }
}

struct ContinueWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let entry: ContinueEntry

    var body: some View {
        content.containerBackground(for: .widget) {
            if family == .systemSmall, let first = entry.shows.first { Cover(entry: first) } else { Color.canvas }
        }
    }

    @ViewBuilder private var content: some View {
        switch family {
        case .accessoryRectangular:
            if let s = entry.shows.first {
                VStack(alignment: .leading, spacing: 2) {
                    Text(s.show.title).font(.headline).lineLimit(1)
                    Text(left(s.show.leftMs)).font(.caption)
                    ProgressView(value: s.show.fraction)
                }
                .widgetURL(link(s.show))
            } else { Text("Nothing in progress").font(.caption) }
        case .accessoryCircular:
            if let s = entry.shows.first {
                Gauge(value: s.show.fraction) { Image(systemName: "play.fill") }.gaugeStyle(.accessoryCircularCapacity).widgetURL(link(s.show))
            } else { Image(systemName: "play.circle") }
        case .systemSmall:
            if let first = entry.shows.first { SmallView(entry: first) } else { EmptyCard() }
        case .systemLarge:
            if entry.shows.isEmpty { EmptyCard() } else { ListView(entries: entry.shows, max: 4) }
        default:
            if entry.shows.isEmpty { EmptyCard() } else { ListView(entries: entry.shows, max: 2) }
        }
    }
}

struct ContinueWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "ContinueWatching", provider: ContinueProvider()) { ContinueWidgetView(entry: $0) }
            .configurationDisplayName("Continue watching")
            .description("Pick up the episode you were watching.")
            .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .accessoryRectangular, .accessoryCircular])
            .contentMarginsDisabled()
    }
}

@main
struct YumeWidgets: WidgetBundle {
    var body: some Widget { ContinueWidget() }
}
