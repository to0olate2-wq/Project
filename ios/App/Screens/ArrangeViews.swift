import PlayerCore
import SwiftUI

/// Your own order: drag groups, or the channels (films, series) of one group. What you move comes first; the rest,
/// and anything new from your provider, follows in the playlist's own order.
struct ArrangeView: View {
    let kind: Kind
    /// nil: the groups; otherwise that group's channels.
    let group: String?
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var groups: [String] = []
    @State private var items: [Channel] = []
    @State private var moved = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    if group == nil {
                        ForEach(groups, id: \.self) { g in Text(g).lineLimit(1) }
                            .onMove { groups.move(fromOffsets: $0, toOffset: $1); moved = true }
                    } else {
                        ForEach(items) { ch in
                            HStack(spacing: 12) {
                                Logo(url: ch.logo, name: ch.shownName, wide: ch.kind == .live)
                                Text(ch.shownName).lineLimit(1)
                            }
                        }
                        .onMove { items.move(fromOffsets: $0, toOffset: $1); moved = true }
                    }
                } footer: {
                    Text("Drag to change the order. New \(word) from your provider come after the ones you moved.")
                }
                if library.hasOwnOrder(kind) && group == nil {
                    Section {
                        Button("Back to the playlist's order", role: .destructive) {
                            library.resetOrder(kind)
                            dismiss()
                        }
                    }
                }
            }
            .environment(\.editMode, .constant(.active))
            .navigationTitle(group ?? "Arrange groups")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        if moved {
                            if let group {
                                library.setChannelOrder(kind, group, items.map(\.id))
                            } else {
                                library.setGroupOrder(kind, groups)
                            }
                        }
                        dismiss()
                    }
                    .bold()
                }
            }
        }
        .onAppear {
            if let group {
                items = library.groupItems(kind, group)
            } else {
                groups = library.arrangedGroups(kind)
            }
        }
    }

    private var word: String {
        if group == nil { return "groups" }
        switch kind {
        case .live: return "channels"
        case .movie: return "films"
        case .series: return "series"
        }
    }
}

/// Rename a channel or give it another picture; empty fields put back the provider's.
struct EditChannelView: View {
    let channel: Channel
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var logo = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        Spacer()
                        Logo(url: logo.isBlank ? channel.logo : logo, name: name.isBlank ? channel.name : name,
                             wide: channel.kind == .live)
                            .scaleEffect(1.8)
                            .frame(height: 90)
                        Spacer()
                    }
                }
                Section {
                    TextField(library.originalName(channel), text: $name)
                        .textInputAutocapitalization(.words)
                } header: {
                    Text("Name")
                } footer: {
                    Text("Leave it empty to use the name your provider gives it. The TV guide stays the same.")
                }
                Section {
                    TextField("https://…", text: $logo)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                } header: {
                    Text("Picture link")
                } footer: {
                    Text("A link to a PNG or JPG picture. Leave it empty to use your provider's.")
                }
                if library.edit(of: channel) != nil {
                    Section {
                        Button("Put back the provider's name and picture", role: .destructive) {
                            library.setEdit(channel, ChannelEdit())
                            dismiss()
                        }
                    }
                }
            }
            .navigationTitle("Rename")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        library.setEdit(channel, ChannelEdit(name: name, logo: logo))
                        dismiss()
                    }
                    .bold()
                }
            }
        }
        .onAppear {
            let e = library.edit(of: channel)
            name = e?.name ?? ""
            logo = e?.logo ?? ""
        }
    }
}
