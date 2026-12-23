using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;

// Vector controls keep the keyboard behavior of native Windows buttons.
sealed class Key : Button {
    public bool Primary;
    public string Glyph;
    public Color Back=Color.FromArgb(28,28,28);
    bool hot, down;
    public Key(){
        FlatStyle=FlatStyle.Flat;FlatAppearance.BorderSize=0;Cursor=Cursors.Hand;
        DoubleBuffered=true;
    }
    protected override void OnMouseEnter(EventArgs e){hot=true;Invalidate();base.OnMouseEnter(e);}
    protected override void OnMouseLeave(EventArgs e){hot=down=false;Invalidate();base.OnMouseLeave(e);}
    protected override void OnMouseDown(MouseEventArgs e){down=true;Invalidate();base.OnMouseDown(e);}
    protected override void OnMouseUp(MouseEventArgs e){down=false;Invalidate();base.OnMouseUp(e);}
    public static GraphicsPath Round(int x,int y,int w,int h,int r){
        var p=new GraphicsPath();int d=r*2;
        p.AddArc(x,y,d,d,180,90);p.AddArc(x+w-d,y,d,d,270,90);
        p.AddArc(x+w-d,y+h-d,d,d,0,90);p.AddArc(x,y+h-d,d,d,90,90);
        p.CloseFigure();return p;
    }
    protected override void OnPaint(PaintEventArgs e){
        var g=e.Graphics;g.Clear(Back);g.SmoothingMode=SmoothingMode.AntiAlias;
        bool lit=Enabled&&Primary;
        var fill=lit?Color.FromArgb(238,238,238):Color.FromArgb(36,36,36);
        var fg=lit?Color.FromArgb(32,32,32):Enabled?Color.FromArgb(238,238,238):Color.FromArgb(140,140,140);
        if(hot&&Enabled)fill=lit?(down?Color.FromArgb(194,194,194):Color.FromArgb(212,212,212)):Color.FromArgb(48,48,48);
        using(var p=Round(1,1,Width-3,Height-3,8))
        using(var brush=new SolidBrush(fill))
        using(var pen=new Pen(Focused&&ShowFocusCues?Color.White:lit?fill:Color.FromArgb(51,51,51),1)){
            g.FillPath(brush,p);g.DrawPath(pen,p);
        }
        int y=(Height-16)/2+(down?1:0);
        int w=TextRenderer.MeasureText(Text,Font).Width;
        int x=Text==""?(Width-16)/2:(Width-w-24)/2;
        using(var line=new Pen(fg,1.6f)){
            line.LineJoin=LineJoin.Round;
            if(Glyph=="hide"){g.DrawLines(line,new[]{new Point(x+1,y+4),new Point(x+8,y+11),new Point(x+15,y+4)});}
            if(Glyph=="link"){g.DrawEllipse(line,x,y+5,5,5);g.DrawEllipse(line,x+11,y+5,5,5);g.DrawLine(line,x+5,y+8,x+11,y+8);}
            if(Glyph=="folder")g.DrawPolygon(line,new[]{new Point(x,y+2),new Point(x+6,y+2),new Point(x+8,y+5),new Point(x+16,y+5),new Point(x+16,y+14),new Point(x,y+14)});
            if(Glyph=="refresh"){g.DrawArc(line,x+1,y+1,14,14,0,310);g.DrawLines(line,new[]{new Point(x+15,y),new Point(x+15,y+5),new Point(x+10,y+5)});}
            if(Glyph=="copy"){g.DrawRectangle(line,x+5,y+5,10,10);g.DrawLines(line,new[]{new Point(x+2,y+11),new Point(x+1,y+11),new Point(x+1,y+1),new Point(x+11,y+1),new Point(x+11,y+2)});}
            if(Glyph=="power"){g.DrawArc(line,x+1,y+2,14,14,-58,296);g.DrawLine(line,x+8,y,x+8,y+8);}
            if(Glyph=="address"){
                x=-8;int a=Width-28;
                g.DrawLines(line,new[]{new Point(a,y+6),new Point(a+5,y+11),new Point(a+10,y+6)});
            }
        }
        TextRenderer.DrawText(g,Text,Font,new Rectangle(x+24,down?1:0,Width-x-26,Height),fg,TextFormatFlags.Left|TextFormatFlags.VerticalCenter|TextFormatFlags.SingleLine);
    }
}

sealed partial class Launcher {
    readonly Key address=new Key();
    readonly TextBox port=new TextBox();
    readonly Label count, uptime;
    readonly ToolTip tips=new ToolTip();
    readonly Color pale=Color.FromArgb(238,238,238);
    static Font Face(float size,bool bold=false){return new Font(bold?"Segoe UI Semibold":"Segoe UI",size,FontStyle.Regular,GraphicsUnit.Pixel);}
    Label TextAt(string text,int x,int y,int w,int h,float size,Color color,bool bold=false){
        var t=new Label{Text=text,ForeColor=color,Font=Face(size,bold),BackColor=Color.Transparent,TextAlign=ContentAlignment.MiddleLeft,UseMnemonic=false};
        t.SetBounds(x,y,w,h);Controls.Add(t);return t;
    }
    Key ActionAt(string text,string icon,int x,int y,int w,Action click){
        var k=new Key{Glyph=icon,Text=text,Font=Face(15,true)};
        k.SetBounds(x,y,w,46);k.Click+=(s,e)=>click();Controls.Add(k);return k;
    }
    void ShowAddresses(){
        var m=new ContextMenuStrip{ShowImageMargin=false,Font=Face(15),BackColor=SystemColors.Menu,ForeColor=SystemColors.MenuText,Renderer=new ToolStripSystemRenderer()};
        foreach(string item in hosts.Items){
            string ip=item;
            var row=m.Items.Add(ip+(ip=="127.0.0.1"?"   Local only":"   Tailscale"));
            row.Height=38;row.Click+=(s,e)=>SwitchAddress(ip);
        }
        m.Closed+=(s,e)=>BeginInvoke(new Action(m.Dispose));m.Show(address,0,address.Height);
    }
    static readonly Color card=Color.FromArgb(28,28,28), edge=Color.FromArgb(51,51,51);
    void Card(Graphics g,int x,int y,int w,int h,Color fill){
        using(var path=Key.Round(x,y,w,h,12))
        using(var brush=new SolidBrush(fill))g.FillPath(brush,path);
    }
    protected override void OnPaint(PaintEventArgs e){
        base.OnPaint(e);var g=e.Graphics;
        g.SmoothingMode=SmoothingMode.AntiAlias;
        using(var brush=new SolidBrush(accent))
        using(var path=Key.Round(28,20,40,40,12))
        using(var pen=new Pen(ink,2.8f)){
            g.FillPath(brush,path);
            g.DrawLines(pen,new[]{new Point(38,33),new Point(45,40),new Point(38,47)});g.DrawLine(pen,49,47,59,47);
        }
        Card(g,28,84,528,172,card);
        Card(g,28,272,528,300,card);
        Card(g,572,84,320,488,card);
        using(var path=Key.Round(339,352,124,46,10))
        using(var fill=new SolidBrush(panel))
        using(var p=new Pen(edge)){g.FillPath(fill,path);g.DrawPath(p,path);}
        if(!code.Visible){
            using(var p=new Pen(accent,2.4f)){
                using(var path=Key.Round(704,160,56,92,10))g.DrawPath(p,path);
                g.DrawLine(p,724,240,740,240);
                g.DrawArc(p,716,188,32,32,220,100);g.DrawArc(p,722,195,20,20,220,100);g.DrawEllipse(p,731,205,2,2);
            }
        }
    }
}
