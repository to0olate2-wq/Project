import PlayerCore
import SwiftUI

/// Combine my playlists: one list made of several, as on Android. Groups with the same name become one; the same
/// stream or film twice shows once. Also edits a combined playlist's name and playlists.
struct CombineView: View {
    /// The combined playlist being changed, or nil for a new one.
    var editing: Playlist? = nil
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var picked: [String] = []
    @State private var working = false
    @State private var problem: String?

    private var choices: [Playlist] { library.playlists.filter { !$0.isCombined } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("All my playlists", text: $name)
                } header: {
                    Text("Name")
                }
                Section {
                    ForEach(choices) { p in
                        Button {
                            if let i = picked.firstIndex(of: p.id) { picked.remove(at: i) } else { picked.append(p.id) }
                        } label: {
                            HStack {
                                Image(systemName: picked.contains(p.id) ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(picked.contains(p.id) ? Theme.accent : .secondary)
                                Text(p.name).foregroundStyle(.primary)
                                Spacer()
                                if let i = picked.firstIndex(of: p.id) {
                                    Text("\(i + 1)").font(.caption.weight(.semibold)).foregroundStyle(.secondary).monospacedDigit()
                                }
                            }
                        }
                    }
                } header: {
                    Text("Playlists in it")
                } footer: {
                    Text("Pick at least two. Their channels, films and series show together: groups with the same name become one, and the same stream or film twice shows once. Where both have it, the one picked first is kept.")
                }
                if let problem {
                    Section { Label(problem, systemImage: "exclamationmark.triangle").foregroundStyle(.orange) }
                }
            }
            .navigationTitle(editing == nil ? "Combine playlists" : "Edit \(editing!.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if working {
                        ProgressView()
                    } else {
                        Button(editing == nil ? "Combine" : "Save") { save() }
                            .disabled(picked.count < 2)
                    }
                }
            }
            .onAppear {
                if let e = editing, picked.isEmpty {
                    name = e.name
                    picked = e.sources.filter { id in choices.contains { $0.id == id } }
                }
            }
        }
    }

    private func save() {
        let ids = picked
        let title = name.trimmingCharacters(in: .whitespaces)
        if let e = editing {
            library.editCombined(e, name: title, sources: ids)
            dismiss()
            return
        }
        working = true
        problem = nil
        Task {
            do {
                try await library.addCombined(name: title, sources: ids)
                dismiss()
            } catch {
                problem = error.localizedDescription
            }
            working = false
        }
    }
}
