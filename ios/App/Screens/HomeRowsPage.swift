import PlayerCore
import SwiftUI

/// Settings → Look → Home rows: drag to put them in order, switch off the ones not wanted.
struct HomeRowsPage: View {
    @Environment(Prefs.self) private var prefs

    var body: some View {
        List {
            Section {
                ForEach(HomeRows.order(prefs.settings.homeOrder), id: \.self) { r in
                    Toggle(HomeRows.name(r), isOn: Binding(
                        get: { !prefs.settings.homeHidden.contains(r) },
                        set: { on in
                            prefs.settings.homeHidden.removeAll { $0 == r }
                            if !on { prefs.settings.homeHidden.append(r) }
                        }))
                }
                .onMove { from, to in
                    var l = HomeRows.order(prefs.settings.homeOrder)
                    l.move(fromOffsets: from, toOffset: to)
                    prefs.settings.homeOrder = l
                }
            } footer: {
                Text("Hold a row by its handle and drag it. A row with nothing in it doesn't show.")
            }
            if !prefs.settings.homeOrder.isEmpty || !prefs.settings.homeHidden.isEmpty {
                Section {
                    Button("Put the rows back as they came") {
                        prefs.settings.homeOrder = []
                        prefs.settings.homeHidden = []
                    }
                }
            }
        }
        .environment(\.editMode, .constant(.active))
        .navigationTitle("Home rows")
        .navigationBarTitleDisplayMode(.inline)
    }
}
